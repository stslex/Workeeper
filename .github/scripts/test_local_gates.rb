# frozen_string_literal: true

require_relative "workflow_expressions"
require_relative "../../documentation/mockups/mutation_harness"
require_relative "../../documentation/mockups/shell_gate"

class MutationHarnessTest < Minitest::Test
  def setup
    @root = Dir.mktmpdir
    @source = File.join(@root, "Probe.kt")
    @original = "// probe\r\nval sample = 42\r\n".b
    File.binwrite(@source, @original)
    File.chmod(0o640, @source)
    File.write(File.join(@root, "settings.gradle.kts"), "")
  end

  def teardown
    FileUtils.remove_entry_secure(@root)
  end

  def run_case(runner, record = nil)
    result = nil
    capture_io do
      result = MutationHarness.case("probe", "Probe.kt", "42", "altered", ":probe:test",
                                    record, root: @root, runner: runner)
    end
    result
  end

  def verdict(output, status)
    calls = []
    runner = lambda do |args, root|
      assert_equal File.realpath(@root), root
      assert_equal @original.sub("42", "altered"), File.binread(@source)
      calls << args
      MutationHarness::Result.new(output, "", args[1] == "--stop" ? 0 : status)
    end
    result = run_case(runner)
    assert_equal [["./gradlew", "--stop"], %w[./gradlew :probe:test --rerun-tasks --no-build-cache
                                               --no-configuration-cache --console=plain]], calls
    assert_equal @original, File.binread(@source)
    result
  end

  def test_compiler_error_restores_exact_input_and_invalidates_the_control
    result = verdict("e: Probe.kt:2 unresolved reference\nOtherTest FAILED\nBUILD FAILED", 1)
    assert_includes result, "INVALID"
    assert_includes result, "DID NOT COMPILE"
  end

  def test_interrupt_restores_the_original_bytes
    runner = lambda do |_, _|
      assert_equal @original.sub("42", "altered"), File.binread(@source)
      File.chmod(0o700, @source)
      raise Interrupt
    end
    assert_raises(Interrupt) { run_case(runner) }
    assert_equal @original, File.binread(@source)
    assert_equal 0o640, File.stat(@source).mode & 0o777
  end

  def test_stop_or_callback_failure_restores_the_source
    runner = ->(_, _) { MutationHarness::Result.new("", "stop failed", 1) }
    assert_raises(MutationHarness::HarnessError) { run_case(runner) }
    assert_equal @original, File.binread(@source)
    ok = ->(_, _) { MutationHarness::Result.new("", "", 0) }
    assert_raises(IOError) { run_case(ok, ->(_) { raise IOError }) }
    assert_equal @original, File.binread(@source)
  end

  def test_empty_test_selection_cannot_confirm_a_mutation
    ["No tests found for given includes: [*RenamedTest*]", "No matching tests found in any candidate test task."].each do |log|
      assert_includes verdict(log, 1), "INVALID"
    end
  end

  def test_reuse_in_any_actionable_task_invalidates_the_run
    ["from cache", "up-to-date"].product([0, 1]).each do |marker, status|
      log = "> Task :probe:test\n3 actionable tasks: 2 executed, 1 #{marker}\n"
      assert_includes verdict(log, status), "INVALID"
    end
    assert_includes verdict("Sample FAILED\n3 actionable tasks: 3 executed", 1), "RED"
    assert_includes verdict("3 actionable tasks: 3 executed", 0), "GREEN"
  end

  def test_missing_tasks_and_reuse_take_priority_over_an_apparent_failure
    assert_includes verdict("Cannot locate tasks that match\nSample FAILED\ne: error:", 1), "NO SUCH GRADLE TASK"
    assert_includes verdict("> Task :probe:test FROM-CACHE\nSample FAILED", 1), "TASK OUTPUT REUSED"
    assert_nil MutationHarness.reused_outputs("> Task :probe:testClasses UP-TO-DATE", ":probe:test")
    assert_nil MutationHarness.reused_outputs("> Task :other:test UP-TO-DATE", ":probe:test")
    assert_equal "> Task :other:test UP-TO-DATE",
                 MutationHarness.reused_outputs("> Task :other:test UP-TO-DATE", "test --tests *Foo*")
  end

  def test_missing_or_ambiguous_anchor_and_invalid_path_never_start_gradle
    runner = ->(*) { flunk "Unexpected Gradle invocation" }
    File.symlink(@source, File.join(@root, "Link.kt"))
    capture_io do
      ["absent", "\r\n"].each do |anchor|
        args = ["--file", "Probe.kt", "--task", ":probe:test", "--find", anchor, "--replace", ""]
        assert_equal 2, MutationHarness.main(args, root: @root, runner: runner)
      end
      ["Link.kt", @source, "../Probe.kt"].each do |path|
        assert_raises(MutationHarness::HarnessError) do
          MutationHarness.case("probe", path, "42", "altered", ":probe:test", root: @root, runner: runner)
        end
      end
    end
    assert_equal @original, File.binread(@source)
  end

  def test_literal_replacement_and_expected_verdict_control_the_exit_code
    runner = lambda do |args, _|
      assert_equal "// probe\r\nval sample = \\1\r\n".b, File.binread(@source)
      assert_equal %w[:probe:test --tests *Foo*], args[1, 3] unless args[1] == "--stop"
      MutationHarness::Result.new("1 actionable task: 1 executed", "", 0)
    end
    args = ["--file", "Probe.kt", "--find", "42", "--replace", '\1', "--task", ":probe:test --tests *Foo*"]
    capture_io do
      { "RED" => 1, "GREEN" => 0, "INVALID" => 1 }.each do |expected, code|
        assert_equal code, MutationHarness.main(args + ["--expect", expected], root: @root, runner: runner)
        assert_equal @original, File.binread(@source)
      end
    end
  end
end

class MockupBaselineTest < WorkflowTest
  def setup
    @rep = ShellGate::Report.new
    @original = ":root { --ink: #000; }\nbody.light { --ink: #fff; }"
  end

  def test_stacked_branch_and_undeclared_change
    steps = workflow("mockup_gate").dig("jobs", "mockup-gate", "steps")
    baseline = only(steps) { |step| step["id"] == "baseline" }
    assert_equal "feature/lower", evaluate(baseline.dig("env", "BASE_REF"), { "github.base_ref" => "feature/lower" })
    assert_includes baseline["run"], 'BASE_BRANCH="${BASE_REF:-dev}"'
    assert_includes baseline["run"], 'BASE=$(git merge-base "origin/$BASE_BRANCH" HEAD)'
    assert_includes baseline["run"], 'echo "base=$BASE"'
    gate = only(steps) { |step| step["run"].to_s.include?('shell_gate.rb --base "$BASE"') }
    assert_equal "${{ steps.baseline.outputs.base }}", gate.dig("env", "BASE")
    changed = @original.sub("#000", "#123")
    [[nil, true], [%w[--ink], false], [%w[--ink --other], true], [%w[--other], true]].each do |allowed, failed|
      report = ShellGate::Report.new
      ShellGate.check_1_root_identical(report, @original, changed, allowed)
      assert_equal failed, report.failed, report.rows.inspect
    end
  end

  def test_allowed_declarations_do_not_hide_an_inline_hex
    args = ShellGate.options(%w[--base abc -v --allow-root-change ink meta])
    assert_equal %w[--ink --meta], args[:allowed]
    diff = "+++ b/mockup.html\n+--ink: #123; --meta: #456; color: #fed;\n"
    ShellGate.check_3_no_new_hex(@rep, diff, args[:allowed])
    assert @rep.failed
    assert_equal 1, @rep.rows.first.last.length
    assert_includes @rep.rows.first.last.first, "#fed  in"
  end

  def test_structure_switcher_default_and_nav_variant
    fixture = '<div class="tools"><div><button title="go" data-s="s-live"></button></div></div>' \
              '<section class="on screen" id="s-live"><div class="nb track"></div></section>'
    ShellGate.check_2_vars_defined(@rep, @original + "var(--ink) var(--sx)")
    ShellGate.check_4_tags_balanced(@rep, fixture)
    ShellGate.check_5_switcher_complete(@rep, fixture)
    ShellGate.check_6_one_default_screen(@rep, fixture)
    ShellGate.check_10_nav_variant_consistent(@rep, fixture)
    refute @rep.failed, @rep.rows.inspect

    invalid = fixture.sub("s-live", "s-other").sub("on screen", "screen").sub("nb track", "nb plain")
    ShellGate.check_2_vars_defined(@rep, @original + "var(--undefined)")
    ShellGate.check_4_tags_balanced(@rep, invalid + "<svg>")
    ShellGate.check_5_switcher_complete(@rep, invalid)
    ShellGate.check_6_one_default_screen(@rep, invalid)
    ShellGate.check_10_nav_variant_consistent(@rep, invalid)
    assert_equal [2, 4, 5, 6, 10], @rep.rows.reject { |row| row[2] }.map(&:first)
  end

  def test_probe_injection_uses_the_rendered_payload_and_removes_the_profile
    directory = nil
    payload = { "stage" => "complete", "targets" => { "s-nav" => true, "s-list" => true } }
    renderer = lambda do |cmd, dir|
      directory = dir
      assert_includes cmd, "--virtual-time-budget=8000"
      assert_includes cmd, "--window-size=420,900"
      assert_includes cmd, "--user-data-dir=#{dir}/chrome-profile"
      html = File.read(cmd.last.delete_prefix("file://"))
      assert_includes html, '["s-nav", "s-list"].forEach'
      refute_includes html, "__TARGETS__"
      assert_equal 1, html.scan("<script>").length
      assert html.end_with?("</body></html>")
      encoded = [JSON.generate(payload)].pack("m0")
      ["<body data-probe=\"#{encoded}\">", "noise", 0]
    end
    assert_equal payload, ShellGate.run_probe("<html><body></body></html>", "stub", false, runner: renderer)
    refute Dir.exist?(directory)
    assert ShellGate.check_probe_targets(@rep, payload)
    error = assert_raises(ShellGate::GateError) do
      ShellGate.run_probe("</body>", "stub", false, runner: ->(*) { ['data-probe-error="A&amp;B"', "", 1] })
    end
    assert_includes error.message, "A&B"
  end

  def test_no_browser_or_incomplete_probe_cannot_pass
    ShellGate.check_render(@rep, "", nil, false)
    assert_equal [nil, 7, 8], @rep.rows.reject { |row| row[2] }.map(&:first)
    assert @rep.rows.last(2).all? { |row| row[3].include?("UNMEASURED") }
    refute ShellGate.check_probe_targets(@rep, { "targets" => { "s-nav" => true } })
  end

  def test_known_negative_fails_on_zero_width_and_a_frozen_pill_fails_too
    pill = { "defaultAtLoad" => false, "reached" => true, "w1" => 0, "w2" => 0,
             "x1" => 0, "x2" => 0, "targetX" => 0, "tabCount" => 3 }
    ShellGate.check_7_nav_pill(@rep, { "pill" => pill }, true)
    log, = capture_io { ShellGate.print_report(@rep, ShellGate::BASE, "f52462c7", "stub") }
    assert_match(/^  \[FAIL\] 7  nav pill renders and tracks$/, log)
    assert_includes log, "width=0px→0px"
    pill.update("w1" => 129, "w2" => 129)
    ShellGate.check_7_nav_pill(@rep, { "pill" => pill }, true)
    refute @rep.rows.last[2]
    pill.update("x2" => 20, "targetX" => 19)
    ShellGate.check_7_nav_pill(@rep, { "pill" => pill }, true)
    assert @rep.rows.last[2]
    pill["targetX"] = 18
    ShellGate.check_7_nav_pill(@rep, { "pill" => pill }, true)
    refute @rep.rows.last[2]
  end

  def test_fab_shape_and_glyphs_change_while_fill_is_stable
    before = { "bg" => "rgb(255, 255, 255)", "radius" => "18px", "rest" => "block", "alt" => "none" }
    after = before.merge("radius" => "28px", "rest" => "none", "alt" => "block")
    payload = { "tokens" => { "max" => "#fff" }, "fab" => { "reached" => true, "before" => before, "after" => after } }
    ShellGate.check_8_fab_morph(@rep, payload, true)
    refute @rep.failed
    ["bg", "radius", "rest", "alt"].each do |key|
      original = after[key]
      after[key] = key == "bg" ? "rgb(255, 0, 0)" : before[key]
      ShellGate.check_8_fab_morph(@rep, payload, true)
      refute @rep.rows.last[2], key
      after[key] = original
    end
  end

  def test_token_exceptions_are_pinned_to_the_value
    Dir.mktmpdir do |dir|
      file = File.join(dir, ShellGate::APP_COLORS)
      FileUtils.mkdir_p(File.dirname(file))
      File.write(file, "private const val DARK_INK: Long = 0xff000000\nconst val LIGHT_INK: Long = 0xffffff\n")
      src = @original.sub("#000;", "#000; --hair-s: #2B333B;")
      ShellGate.check_9_token_parity(@rep, src, dir)
      refute @rep.failed, @rep.rows.inspect
      ShellGate.check_9_token_parity(@rep, src.sub("#2B333B", "#2B333C"), dir)
      assert @rep.failed
      assert_includes @rep.rows.last.last.first, "dark --hair-s:#2B333C"
    end
  end
end
