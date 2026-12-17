# frozen_string_literal: true

require_relative "workflow_expressions"

class UiCheckoutTest < WorkflowTest
  def setup
    @jobs = workflow("ui_tests").fetch("jobs")
    @ios = workflow("ios_ui_tests")
  end

  def test_direct_and_bridged_ios_keep_the_dispatch_or_caller_commit
    dispatched, moved, pin = %w[a b c].map { |char| char * 40 }
    branch = "refs/heads/ci/candidate"
    bridge = @jobs.fetch("ios-tests")
    assert evaluate(bridge.fetch("if"), { "inputs.test_suite" => "ios" })
    assert_equal "./.github/workflows/ios_ui_tests.yml", bridge["uses"]
    ref = checkout(@ios.dig("jobs", "ios-ui-tests")).dig("with", "ref")
    default = @ios.dig("on", "workflow_dispatch", "inputs", "ref", "default")
    assert_equal "", default
    [[default, dispatched], [pin, pin]].each do |request, expected|
      context = { "github.sha" => dispatched, "github.ref" => branch, "inputs.ref" => request }
      forwarded = evaluate(bridge.dig("with", "ref"), context)
      [evaluate(ref, context), forwarded, evaluate(ref, context.merge("inputs.ref" => forwarded))].each do |selected|
        assert_equal expected, selected == branch ? moved : selected
      end
    end
  end

  def test_sync_and_installed_app_commands_run_on_the_selected_checkout
    steps = @ios.dig("jobs", "ios-ui-tests", "steps")
    sync = only(steps) { |s| s["run"].to_s.include?("prove_ios_install_epoch_sync.rb") }
    installed = only(steps) { |s| s["run"].to_s.include?("run_ios_app.rb") }
    [sync, installed].each { |step| unconditional(step) }
    assert_equal ["source .github/scripts/with_ios_simulator.sh",
                  'ruby .github/scripts/prove_ios_install_epoch_sync.rb --simulator "$WORKEEPER_DATABASE_TEST_SIMULATOR"'],
                 sync["run"].lines.map(&:strip)
    assert_equal "ruby .github/scripts/run_ios_app.rb", installed["run"].strip
    assert_operator steps.index(sync), :<, steps.index(installed)
  end

  def test_manual_all_selects_only_android_suites
    context = { "github.event_name" => "workflow_dispatch", "inputs.test_suite" => "all" }
    %w[smoke-tests regression-tests ios-tests].each do |job|
      assert_equal job != "ios-tests", evaluate(@jobs.dig(job, "if"), context)
    end
  end

  def test_scheduled_android_suites_keep_testing_dev
    context = { "github.event_name" => "schedule", "github.ref" => "refs/heads/master",
                "github.sha" => "a" * 40, "inputs.ref" => "", "inputs.test_suite" => "" }
    refute evaluate(@jobs.dig("ios-tests", "if"), context)
    %w[smoke-tests regression-tests].each do |name|
      assert evaluate(@jobs.dig(name, "if"), context)
      assert_equal "dev", evaluate(checkout(@jobs.fetch(name)).dig("with", "ref"), context)
    end
  end
end

class IosWorkflowTest < WorkflowTest
  def setup
    build = workflow("android_build_unified")
    @triggers = build.fetch("on")
    @job = build.dig("jobs", "kmp-ios-kit-smoke")
    @steps = @job.fetch("steps")
    @selector = only(@steps) { |s| s["id"] == "selector" }
  end

  def mode(overrides = {})
    ref = "refs/pull/42/merge"
    direct = @job.dig("env", "DIRECT_WORKFLOW").gsub("${{ github.repository }}", "owner/repo")
                 .gsub("${{ github.ref }}", ref)
    context = {
      "github.event_name" => "pull_request", "github.ref" => ref, "github.event.pull_request.number" => 42,
      "github.event.pull_request.head.sha" => "b" * 40, "github.event.pull_request.base.ref" => "dev",
      "github.base_ref" => "dev", "env.DIRECT_WORKFLOW" => direct, "inputs.ref" => "",
      "github.workflow_ref" => "owner/repo/.github/workflows/android_build_unified.yml@#{ref}"
    }.merge(overrides)
    mode = evaluate(@selector.dig("env", "MODE"), context)
    target = evaluate(@selector.dig("env", "TARGET"), context)
    target == "dev" && context["github.base_ref"] == "dev" ? mode : "full"
  end

  def test_only_direct_dev_pr_selects_compile_only
    lines = @selector.fetch("run").lines(chomp: true)
    guard = 'if [[ "$TARGET" != dev || "$GITHUB_BASE_REF" != dev ]]; then MODE=full; fi'
    assert_operator lines.index(guard), :<, lines.index('echo "mode=$MODE" >> "$GITHUB_OUTPUT"')
    assert_equal "compile-only", mode
    {
      "github.event_name" => %w[push workflow_dispatch workflow_call pull_request_target],
      "github.event.pull_request.number" => [""], "github.event.pull_request.head.sha" => [""],
      "github.event.pull_request.base.ref" => ["", "DEV"], "github.base_ref" => ["", "Dev"],
      "github.workflow_ref" => ["", "owner/repo/.github/workflows/caller.yml@refs/pull/42/merge"],
      "inputs.ref" => ["a" * 40, "refs/heads/dev"]
    }.each do |key, values|
      values.each { |value| assert_equal "full", mode(key => value), "#{key}=#{value}" }
    end
    %w[Dev master other].each do |base|
      assert_equal "full", mode("github.event.pull_request.base.ref" => base, "github.base_ref" => base)
    end
  end

  def test_required_job_and_entry_points
    assert_equal "KMP iOS kit smoke", @job["name"]
    assert_equal "macos-26", @job["runs-on"]
    unconditional(@job)
    assert_equal({ "branches" => %w[master dev] }, @triggers["push"])
    assert_nil @triggers.fetch("pull_request")
    assert_nil @triggers.fetch("workflow_dispatch")
    assert_equal ["ref"], @triggers.dig("workflow_call", "inputs").keys
    assert_equal "${{ inputs.ref || github.sha }}", checkout(@job).dig("with", "ref")
  end

  def test_runtime_steps_and_upload_are_full_only
    ["compile-only", "full", ""].each do |mode|
      full = mode != "compile-only"
      context = { "steps.selector.outputs.mode" => mode, "steps.native.outcome" => full ? "failure" : "skipped",
                  "github.event_name" => full ? "workflow_dispatch" : "pull_request",
                  "github.ref" => full ? "refs/heads/dev" : "refs/pull/42/merge", "steps.konan.outputs.cache-hit" => "false" }
      selected = @steps.select { |s| evaluate(s.fetch("if", "true"), context) }
      commands = selected.map { |s| s["run"] }.join("\n")
      assert_equal full ? 0 : 1, commands.scan(":compileKmpIosPrChecks").length
      [":verifyKmpIosSimulatorTests", "source .github/scripts/with_ios_simulator.sh"].each do |command|
        assert_equal full ? 1 : 0, commands.scan(command).length
      end
      refute_match(/simctl (create|boot|shutdown|delete)|test-without-building|linkDebugTest/, commands)
      assert_includes commands, "generic/platform=iOS Simulator"
      assert_includes commands, "EXCLUDED_ARCHS=x86_64 WORKKEEPER_CI_GRADLE=YES build-for-testing"
      assert_includes commands, "check_ios_products.sh"
      upload = only(@steps) { |s| s["uses"].to_s.start_with?("actions/upload-artifact@") }
      assert_equal full, selected.include?(upload)
      assert_equal full, evaluate(upload["if"], context, success: false)
      assert_equal "error", upload.dig("with", "if-no-files-found")
    end
  end
end
