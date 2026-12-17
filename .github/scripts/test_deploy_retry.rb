# frozen_string_literal: true

require_relative "workflow_expressions"
require_relative "release_pr_guard"

class ProductionRetryTest < WorkflowTest
  RESULTS = %w[success skipped failure cancelled].freeze
  EXPECTED = {
    [false, false] => %w[success success success],
    [true, false] => %w[skipped success success],
    [false, true] => %w[success skipped skipped],
    [true, true] => %w[skipped skipped skipped]
  }.freeze
  STATES = [{}, { guard: "failure" }, { guard: "skipped" }, { guard: "cancelled" },
            { guard: "" }, { sha: "" }, { cancelled: true }].freeze

  def setup
    prod = workflow("android_deploy_prod")
    @inputs = prod.dig("on", "workflow_dispatch", "inputs")
    @jobs = prod.fetch("jobs")
  end

  def scheduled(name, flags, guard: "success", sha: "a" * 40, cancelled: false, **results)
    job = @jobs.fetch(name)
    results[:guard] = guard
    context = { "inputs.skip_buid_checks" => flags.first, "inputs.skip_ui_tests" => flags.last,
                "needs.guard.outputs.sha" => sha }
    needs = Array(job.fetch("needs"))
    needs.each { |key| context["needs.#{key}.result"] = results.fetch(key.to_sym) }
    success = needs.all? { |key| results[key.to_sym] == "success" }
    evaluate(job.fetch("if"), context, success: success, cancelled: cancelled)
  end

  def test_retry_inputs_dependencies_and_pinned_revision
    %w[skip_buid_checks skip_ui_tests].each do |flag|
      assert_equal "boolean", @inputs.dig(flag, "type")
      assert_equal false, @inputs.dig(flag, "default")
    end
    assert_equal "${{ steps.resolve.outputs.sha }}", @jobs.dig("guard", "outputs", "sha")
    pin = "${{ needs.guard.outputs.sha }}"
    [%w[build android_build_unified guard], %w[ui_tests ui_tests guard build],
     %w[ios_ui_tests ios_ui_tests guard build], %w[deploy_wear android_deploy_wear guard deploy]].each do |name, file, *needs|
      job = @jobs.fetch(name)
      assert_equal "./.github/workflows/#{file}.yml", job["uses"]
      assert_equal needs.sort, Array(job["needs"]).sort
      assert_equal pin, job.dig("with", "ref")
    end
    assert_equal "smoke", @jobs.dig("ui_tests", "with", "test_suite")
    deploy = @jobs.fetch("deploy")
    assert_equal %w[build guard ios_ui_tests ui_tests], deploy.fetch("needs").sort
    assert_equal "production", deploy["environment"]
    assert_equal pin, checkout(deploy).dig("with", "ref")
  end

  def test_guard_pins_dispatch_commit_and_rejects_moved_release_pr
    dispatched = "a" * 40
    moved = "b" * 40
    branch = "refs/heads/release/release-v.1.2.3"
    selected = evaluate(checkout(@jobs.fetch("guard")).dig("with", "ref"),
                        { "github.sha" => dispatched, "github.ref" => branch })
    pinned = selected == branch ? moved : selected
    assert_equal dispatched, pinned
    pr = { "number" => 42, "mergeable" => "MERGEABLE", "mergeStateStatus" => "CLEAN" }
    capture_io do
      assert_equal "PASS", ReleasePrGuard.decide(pr.merge("headRefOid" => dispatched), pinned).first
      assert_equal "FAIL", ReleasePrGuard.decide(pr.merge("headRefOid" => moved), pinned).first
    end
    { "guard" => "steps.resolve.outputs.sha", "deploy" => "needs.guard.outputs.sha" }.each do |job, source|
      check = only(@jobs.dig(job, "steps")) { |s| s["run"].to_s.include?("release_pr_guard.rb") }
      assert_equal pinned, evaluate(check.dig("env", "PINNED_SHA"), { source => pinned })
      assert_includes check.fetch("run"), '--head "$PINNED_SHA"'
    end
  end

  def test_guard_checks_nonempty_dispatch_sha_before_export
    step = only(@jobs.dig("guard", "steps")) { |s| s["id"] == "resolve" }
    assert_equal "${{ github.sha }}", step.dig("env", "EVENT_SHA")
    required = ['sha="$(git rev-parse HEAD)"', 'if [[ -z "$EVENT_SHA" || "$sha" != "$EVENT_SHA" ]]; then',
                "exit 1", "fi", 'echo "sha=$sha" >> "$GITHUB_OUTPUT"']
    assert_equal required, step.fetch("run").lines.map(&:strip).select { |line| required.include?(line) }
  end

  def test_skipping_only_build_requires_both_suites
    flags = [true, false]
    %w[ui_tests ios_ui_tests].each { |name| assert scheduled(name, flags, build: "skipped") }
    refute scheduled("deploy", flags, build: "skipped", ui_tests: "skipped", ios_ui_tests: "skipped")
  end

  def test_scheduling
    STATES.product(EXPECTED.keys, RESULTS).each do |state, flags, result|
      build, android, ios = EXPECTED.fetch(flags)
      assert_equal state.empty? && build == "success", scheduled("build", flags, **state)
      { "ui_tests" => android, "ios_ui_tests" => ios }.each do |job, suite|
        expected = state.empty? && result == build && suite == "success"
        assert_equal expected, scheduled(job, flags, build: result, **state)
      end
      assert_equal state.empty? && result == "success", scheduled("deploy_wear", flags, deploy: result, **state)
    end
  end

  def test_deploy_eligibility_for_all_256_combinations
    STATES.each do |state|
      EXPECTED.keys.product(RESULTS, RESULTS, RESULTS).each do |flags, build, android, ios|
        eligible = scheduled("deploy", flags, build: build, ui_tests: android, ios_ui_tests: ios, **state)
        assert_equal state.empty? && EXPECTED.fetch(flags) == [build, android, ios], eligible,
                     [state, flags, build, android, ios].inspect
      end
    end
  end
end
