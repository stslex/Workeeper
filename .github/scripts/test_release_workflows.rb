# frozen_string_literal: true

require_relative "workflow_expressions"

class ReleaseWorkflowTest < DisposableRepoTest
  # Only run local selection steps in a disposable repository. Inspect upload steps as data.
  def outputs(script, env = {})
    output = "#{@repo}/outputs"
    File.write(output, "")
    command("bash", "-eo", "pipefail", "-c", script, env: env.merge("GITHUB_OUTPUT" => output))
    File.readlines(output, chomp: true).to_h { |line| line.split("=", 2) }
  end

  def test_cut_proves_both_branches_and_only_opens_the_verified_release
    cut = workflow("cut_release").dig("jobs", "cut")
    unconditional(cut)
    steps = cut.fetch("steps")
    ordered = %w[bump name expect commit branch proof pr].map { |id| only(steps) { |s| s["id"] == id } }
    assert_equal ordered, ordered.sort_by { |step| steps.index(step) }
    ordered[0...-1].each { |step| unconditional(step) }
    bump, name, _, _, branch, proof, pr = ordered
    assert_includes bump["run"], 'branch="release/release-v.${version_name}"'
    assert_equal "${{ inputs.dry_run }}", name.dig("env", "DRY_RUN")
    assert_equal "${{ steps.bump.outputs.branch }}", name.dig("env", "RELEASE_BRANCH")
    assert_equal "${{ github.run_id }}", name.dig("env", "RUN_ID")
    assert_equal "${{ steps.name.outputs.branch }}", branch.dig("env", "BRANCH")
    assert_equal "${{ steps.branch.outputs.commit }}", proof.dig("env", "COMMIT")
    assert_equal "${{ steps.expect.outputs.parent }}", proof.dig("env", "PARENT")
    assert_includes proof["run"], "release_bump_guard.rb --commit bump-commit.json"
    assert_includes proof["run"], '--parent "$PARENT" --path gradle/libs.versions.toml || decision=$?'
    assert_equal pr, only(steps) { |s| s["run"].to_s.include?("gh pr create") }
    assert_equal "${{ steps.branch.outputs.branch }}", pr.dig("env", "BRANCH")
    argv = Shellwords.split(pr["run"].split("gh pr create", 2).last.gsub("\\\n", " "))
    assert_equal "$BRANCH", argv[argv.index("--head") + 1]
    assert_equal "master", argv[argv.index("--base") + 1]
    release = "release/release-v.1.2.3"
    { true => "ci/bump-dry-run-45", false => release }.each do |dry, expected|
      selected = outputs(name["run"], "DRY_RUN" => dry.to_s, "RUN_ID" => "45", "RELEASE_BRANCH" => release)
      assert_equal expected, selected["branch"]
      assert_equal !dry, evaluate(pr["if"], { "inputs.dry_run" => dry })
      refute evaluate(pr["if"], { "inputs.dry_run" => dry }, success: false)
    end
  end

  def test_wear_retry_resolves_the_tag_even_after_head_advances_and_uploads_only_wear
    wear = workflow("android_deploy_wear")
    assert wear.dig("on", "workflow_dispatch", "inputs", "tag", "required")
    jobs = wear.fetch("jobs")
    assert_equal %w[deploy resolve], jobs.keys.sort
    resolver = only(jobs.dig("resolve", "steps")) { |s| s["id"] == "resolve" }
    assert_equal "${{ inputs.tag }}", resolver.dig("env", "IN_TAG")
    git("init", "--quiet")
    Dir.mkdir("#{@repo}/gradle")
    File.write("#{@repo}/gradle/libs.versions.toml", "versionName = \"1.2.3\"\nversionCode = \"42\"\n")
    git("add", "gradle")
    %w[tagged later].each { |message| git("commit", "--quiet", "--allow-empty", "-m", message) }
    tag = "release-v.1.2.3"
    git("tag", tag, "HEAD^")
    assert_equal git("rev-parse", "HEAD^"), outputs(resolver["run"], "IN_TAG" => tag)["sha"]
    assert_equal "${{ steps.resolve.outputs.sha }}", jobs.dig("resolve", "outputs", "sha")
    assert_equal "resolve", jobs.dig("deploy", "needs")
    steps = jobs.dig("deploy", "steps")
    clone = checkout(jobs.fetch("deploy"))
    assert_equal "${{ needs.resolve.outputs.sha }}", clone.dig("with", "ref")
    upload = only(steps) { |s| s["run"].to_s.include?("fastlane ") }
    assert_equal %w[bundle exec fastlane deploy_wear], Shellwords.split(upload["run"])
    [jobs["resolve"], resolver, jobs["deploy"], clone, upload].each { |item| unconditional(item) }
    assert_operator steps.index(clone), :<, steps.index(upload)
    lane = File.read("#{ROOT}/fastlane/Fastfile").split("lane :deploy_wear do", 2).last.split("\n  end", 2).first
    assert_equal 1, lane.scan("upload_to_play_store(").size
    assert_includes lane.split("upload_to_play_store(").last, "aab: WEAR_AAB,"
    refute_match(/:app:store:|PHONE_AAB|^\s*deploy\b/, lane)
  end

  def test_release_tag_attaches_the_built_store_apk_to_the_same_tag
    flow = workflow("github_release_apk")
    assert_includes flow.dig("on", "push", "tags"), "release-*"
    job = flow.dig("jobs", "build-and-release")
    unconditional(job)
    steps = job.fetch("steps")
    build = only(steps) { |s| s["run"].to_s.include?(":app:store:assembleRelease") }
    assert_equal %w[./gradlew :app:store:assembleRelease --stacktrace], Shellwords.split(build["run"])
    collect = only(steps) { |s| s["id"] == "collect_apk" }
    tag = only(steps) { |s| s["id"] == "tag" }
    release = only(steps) { |s| s["uses"].to_s.start_with?("softprops/action-gh-release@") }
    [build, collect, tag, release].each { |step| unconditional(step) }
    [[build, collect], [collect, release], [tag, release]].each { |a, b| assert_operator steps.index(a), :<, steps.index(b) }
    assert_raises(RuntimeError) { outputs(collect["run"]) }
    apk = "app/store/build/outputs/apk/release/fixture.apk"
    FileUtils.mkdir_p(File.dirname("#{@repo}/#{apk}"))
    FileUtils.touch("#{@repo}/#{apk}")
    path = outputs(collect["run"])["apk_path"]
    name = outputs(tag["run"].gsub("${{ inputs.tag_name }}", ""), "GITHUB_REF" => "refs/tags/release-v.1.2.3")["tag"]
    assert_equal apk, evaluate(release.dig("with", "files"), { "steps.collect_apk.outputs.apk_path" => path })
    assert_equal "release-v.1.2.3", evaluate(release.dig("with", "tag_name"), { "steps.tag.outputs.tag" => name })
  end
end
