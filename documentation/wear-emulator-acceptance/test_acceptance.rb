# SPDX-License-Identifier: GPL-3.0-only
# Offline parser and ledger checks. These tests use no ADB, Gradle or emulator.
require "minitest"
require "minitest/autorun" if $PROGRAM_NAME == __FILE__
require "json"
require "pathname"
require "rexml/document"
require "rubygems/package"
require "set"
require "stringio"
require "tmpdir"

require_relative "acceptance_model"
require_relative "adb_acceptance"
require_relative "configure_cell"
require_relative "run_mutations"

class WearAcceptanceTest < Minitest::Test
  M = AcceptanceModel
  A = AdbAcceptance
  C = ConfigureCell
  InvalidEvidence = M::InvalidEvidence
  ObservedFailure = M::ObservedFailure

  BOOT = "12c90163-e223-412e-bd25-a40e776ad999"
  PACKAGE = "io.github.stslex.workeeper.dev"
  KEY = "0|io.github.stslex.workeeper.dev|35501|null|10083"
  DEADLINE = "io.github.stslex.workeeper.ongoing.stop_at_elapsed_ms"
  IDENTITY = ["io.github.stslex.workeeper.wear.acceptance.WearActivityAcceptanceTest",
              "fixtureRendersThroughRealActivity"].freeze
  ASSERTIONS = %w[
    AssertionError java.lang.AssertionError junit.framework.AssertionFailedError
    junit.framework.ComparisonFailure org.junit.ComparisonFailure
    org.opentest4j.AssertionFailedError org.junit.internal.ArrayComparisonFailure
  ].freeze
  CASE_ID = "manual/api36/system-tile"

  def sample(time, key: KEY, pid: nil, birth: nil, boot: BOOT, after_ms: time + 20)
    M::Observation.new(boot, time, after_ms, key, pid, birth)
  end

  def in_temp
    Dir.mktmpdir("wear-acceptance-") { |dir| yield Pathname(dir).realpath }
  end

  # Preserve inherited methods and their visibility on both Minitest 5 and 6.
  def with_stubs(receiver, replacements, &test)
    return test.call if replacements.empty?

    name, replacement = replacements.first
    singleton = receiver.singleton_class
    original = singleton.instance_method(name)
    local = original.owner == singleton
    private_method = singleton.private_method_defined?(name)
    singleton.send(:define_method, name) do |*args, **keys, &operation|
      if keys.empty?
        replacement.call(*args, &operation)
      else
        replacement.call(*args, **keys, &operation)
      end
    end
    begin
      with_stubs(receiver, replacements.drop(1).to_h, &test)
    ensure
      singleton.send(:remove_method, name)
      if local
        singleton.send(:define_method, name, original)
        singleton.send(:private, name) if private_method
      end
    end
  end

  def manual_args(cohort, files, status: "BLOCKED", reason: "A reviewed limitation")
    ["record-manual", "--cohort", cohort.to_s, "--case", CASE_ID, "--status", status,
     "--reason", reason] + files.flat_map { |file| ["--artifact", file.to_s] }
  end

  def manual_plan
    { "cohort" => "manual-test", "source" => { "head" => "test" },
      "expected" => { CASE_ID => { "kind" => "manual" } } }
  end
end

class MatrixEvidenceTest < WearAcceptanceTest
  def test_matrix_has_exact_sixteen_unique_cells
    cells = M.matrix
    assert_equal 16, cells.size
    assert_equal 16, cells.map(&:id).uniq.size
    assert_equal [30, 36], cells.map(&:api).uniq.sort
    assert_equal [192, 240], cells.map(&:dp).uniq.sort
    assert_equal %w[en ru], cells.map(&:locale).uniq.sort
    assert_equal %w[1.00 1.24], cells.map(&:font).uniq.sort
  end

  def test_all_required_lifecycle_and_manual_rows_remain_required
    inventory = M.expected_inventory
    counts = inventory.values.group_by { |row| row.fetch("kind") }.transform_values(&:size)
    assert_equal({ "ui" => 16, "lifecycle" => 18, "ambient_expiry" => 4, "manual" => 34 }, counts)
    [30, 36].each { |api| assert_includes inventory, "manual/api#{api}/ambient-capabilities" }
    rows = inventory.transform_values { { "status" => "PASS" } }
    assert_equal "PASS", M.inventory_result(rows)["status"]
    inventory.each_key do |missing|
      partial = rows.dup
      partial.delete(missing)
      result = M.inventory_result(partial)
      assert_equal "BLOCKED", result["status"], missing
      assert_includes result["missing"], missing
    end
  end

  def test_unknown_na_or_skipped_rows_cannot_turn_into_green
    rows = M.expected_inventory.transform_values { { "status" => "PASS" } }
    first = rows.keys.first
    %w[N/A SKIP UNKNOWN].each do |status|
      assert_raises(InvalidEvidence, status) { M.inventory_result(rows.merge(first => { "status" => status })) }
    end
    assert_raises(InvalidEvidence) { M.inventory_result(rows.merge("ui/extra" => { "status" => "PASS" })) }
    assert_equal "FAIL", M.inventory_result(rows.merge(first => { "status" => "FAIL" }))["status"]
  end

  def test_passive_trials_require_measured_integer_fifteen_second_timeout
    M.validate_passive_timeout("screenOffTimeoutMs" => 15_000)
    assert_raises(InvalidEvidence) { M.validate_passive_timeout({}) }
    [120_000, "15000", 15_000.0, true, nil].each do |value|
      assert_raises(InvalidEvidence, value.inspect) { M.validate_passive_timeout("screenOffTimeoutMs" => value) }
    end
  end

  def test_config_uses_actual_resources_and_rejects_matrix_drift
    cell = M.cell_by_id("api36-192-ru-1.24")
    good = { "api" => 36, "screenWidthDp" => 192, "screenHeightDp" => 192, "locale" => "ru",
             "fontScale" => 1.24, "isScreenRound" => true }
    M.validate_config(good, cell)
    wrong = { "api" => 30, "screenWidthDp" => 240, "screenHeightDp" => 240, "locale" => "en",
              "fontScale" => 1, "isScreenRound" => false }
    wrong.each do |key, value|
      assert_raises(InvalidEvidence, key) { M.validate_config(good.merge(key => value), cell) }
    end
    assert_raises(InvalidEvidence) { M.validate_config(good.reject { |key, _| key == "fontScale" }, cell) }
  end

  def test_ui_receipt_rejects_stale_token_wrong_method_or_preview_claim
    cell = M.cell_by_id("api36-192-en-1.00")
    config = { "api" => 36, "screenWidthDp" => 192, "screenHeightDp" => 192, "locale" => "en",
               "fontScale" => 1, "isScreenRound" => true }
    good = { "schema" => 1, "acceptanceCellId" => "fresh-id", "fixture" => "active_boundary", "status" => "PASS",
             "method" => "actualMethod", "hostType" => "real-MainActivity", "configuration" => config,
             "sourceClassification" => "SYNTHETIC_RUNTIME", "startedAtEpochMs" => 123, "finishedAtEpochMs" => 456,
             "artifacts" => ["config.json", "first-view.png"] }
    args = [config, cell, "fresh-id", "active_boundary", "actualMethod"]
    M.validate_ui_receipt(good, *args)
    invalid = [["acceptanceCellId", "stale-id"], ["method", "wrongMethod"],
               ["sourceClassification", "STATIC_PREVIEW"], ["status", "BLOCKED"],
               ["artifacts", []], ["artifacts", ["../file"]], ["finishedAtEpochMs", 122]]
    invalid.each do |key, value|
      assert_raises(InvalidEvidence, "#{key}=#{value.inspect}") { M.validate_ui_receipt(good.merge(key => value), *args) }
    end
  end
end

class NotificationEvidenceTest < WearAcceptanceTest
  def test_api30_user_all_list_and_colon_record_preserve_exact_target_identity
    key = "0|io.github.stslex.workeeper.dev|35501|null|10064"
    mixed = "0|com.google.android.apps.wearable.settings|4137|null|1000\n#{key}\n-1|android|19|null|1000\n"
    record = "NotificationRecord(0x02a20104: pkg=io.github.stslex.workeeper.dev user=UserHandle{0} " \
             "id=35501 tag=null importance=2 key=#{key}: Notification(channel=ongoing_workout " \
             "shortcut=null contentView=null))\n      #{DEADLINE}=Long (1009510)\n"
    assert_equal key, M.notification_key(mixed, PACKAGE, 0)
    assert_equal 1_009_510, M.notification_deadline(record, key)
    assert_nil M.notification_key("-1|io.github.stslex.workeeper.dev|35501|null|10064", PACKAGE, 0)
    assert_raises(InvalidEvidence) { M.notification_key(mixed.sub("-1|android", "-2|android"), PACKAGE, 0) }
    [record.sub(key, key + "1"), record.sub(": Notification(", ": unrelated(")].each do |bad|
      assert_raises(InvalidEvidence, bad) { M.notification_deadline(bad, key) }
    end
  rescue InvalidEvidence => e
    flunk "Valid API30 notification data was rejected: #{e.message}"
  end

  def test_selects_exact_user_package_id_and_null_tag
    unrelated = ["10|io.github.stslex.workeeper.dev|35501|null|1010083",
                 "0|io.github.stslex.workeeper|35501|null|10082",
                 "0|io.github.stslex.workeeper.dev|35502|null|10083",
                 "0|io.github.stslex.workeeper.dev|35501|other|10083"]
    assert_nil M.notification_key(unrelated.join("\n"), PACKAGE, 0)
    assert_equal KEY, M.notification_key((unrelated + [KEY]).join("\n"), PACKAGE, 0)
    assert_raises(InvalidEvidence) { M.notification_key("#{KEY}\n#{KEY}", PACKAGE, 0) }
  end

  def test_empty_success_differs_from_malformed_or_failed_list
    assert_nil M.notification_key("", PACKAGE, 0)
    ["error: service unavailable", "Unknown command: list", "0|broken", "Permission Denial: blocked",
     "Error occurred. Check logcat for details. stale"].each do |output|
      assert_raises(InvalidEvidence, output) { M.notification_key(output, PACKAGE, 0) }
    end
  end

  def test_reads_actual_long_dump_format_and_rejects_missing_duplicate_or_wrong_key
    record = "NotificationRecord(0x123: pkg=#{PACKAGE} id=35501 key=#{KEY})\n  #{DEADLINE}=Long (671005)\n"
    assert_equal 671_005, M.notification_deadline(record, KEY)
    [record.sub(KEY, "wrong"), record.sub("671005", "NaN"), record.sub("671005", "0"),
     record + "#{DEADLINE}=123\n", ""].each do |bad|
      assert_raises(InvalidEvidence, bad) { M.notification_deadline(bad, KEY) }
    end
  end
end

class MonotonicEvidenceTest < WearAcceptanceTest
  def test_calibration_rejects_missing_stale_or_incompatible_clock
    M.validate_elapsed_calibration({ "elapsedRealtimeMs" => 1029 }, 1000, 1020)
    [[{}, 1000, 1020], [{ "elapsedRealtimeMs" => 999 }, 1000, 1020],
     [{ "elapsedRealtimeMs" => 1030 }, 1000, 1020], [{ "elapsedRealtimeMs" => 1010 }, 1020, 1000]].each do |args|
      assert_raises(InvalidEvidence, args.inspect) { M.validate_elapsed_calibration(*args) }
    end
  end

  def test_retention_cannot_catch_up_after_stall_or_late_refresh
    M.validate_retention_progress(sample(10_100), sample(9900), 11_000)
    assert_raises(InvalidEvidence) { M.validate_retention_progress(sample(13_000), sample(9900), 15_000) }
    assert_raises(InvalidEvidence) { M.validate_retention_progress(sample(14_000), sample(13_800), 11_000) }
  end

  def test_retention_observer_rejects_more_than_500ms_but_keeps_refresh_budget
    M.validate_retention_progress(sample(10_400), sample(9900), 10_200)
    assert_raises(InvalidEvidence) { M.validate_retention_progress(sample(10_401), sample(9900), 12_000) }
    assert_raises(InvalidEvidence) do
      M.validate_retention_progress(sample(10_100, after_ms: 10_601), sample(9900), 12_000)
    end
    M.validate_retention_progress(sample(10_100), sample(9900), 8200)
    assert_raises(InvalidEvidence) { M.validate_retention_progress(sample(10_100), sample(9900), 8100) }
  end

  def test_elapsed_clock_requires_raw_centisecond_pair
    assert_equal 123_450, M.uptime_ms("123.45 999.00\n")
    ["123", "123.45", "-1.00 0.00", "123.45 0.00\nstale", "NaN 0"].each do |text|
      assert_raises(InvalidEvidence, text) { M.uptime_ms(text) }
    end
  end

  def test_pid_starttime_parser_handles_spaces_and_parentheses
    fields = ["S"] + ["0"] * 18 + %w[12345 42 99]
    text = "321 (a name (with parentheses)) " + fields.join(" ")
    assert_equal 12_345, M.process_birth(text, 321)
    assert_raises(InvalidEvidence) { M.process_birth(text, 123) }
    assert_raises(InvalidEvidence) { M.process_birth("321 (app) S 0", 321) }
  end

  def test_reboot_stale_time_and_partial_process_identity_are_inconclusive
    first = sample(1000)
    M.validate_observation(sample(1030), first)
    [sample(1030, boot: "00000000-0000-0000-0000-000000000000"),
     sample(1010), sample(1030, after_ms: 1029), sample(1030, pid: 12)].each do |value|
      assert_raises(InvalidEvidence, value.inspect) { M.validate_observation(value, first) }
    end
    assert_raises(InvalidEvidence) { M.boot_id("missing") }
  end

  def test_removal_before_deadline_is_failure_with_centisecond_precision
    observations = [sample(9700), sample(9900, key: nil)]
    [10_000, 9930].each do |deadline|
      assert_raises(ObservedFailure, deadline.to_s) { M.removal_result(observations, deadline) }
    end
    uncertain = M.removal_result(observations, 9925)
    assert_equal [9700, 9930], uncertain["removal_interval_ms"]
    assert_equal 10, uncertain["clock_precision_ms"]
  end

  def test_removal_watchdog_requires_quantized_upper_bound
    assert_raises(InvalidEvidence) { M.removal_result([sample(14_780), sample(14_980, key: nil)], 10_000) }
    result = M.removal_result([sample(14_770), sample(14_970, key: nil)], 10_000)
    assert_equal [14_770, 15_000], result["removal_interval_ms"]
    assert_equal 10, result["clock_precision_ms"]
  end

  def test_removal_has_a_real_bracket_and_no_live_app
    rows = [sample(9900), sample(10_100), sample(10_300, key: nil)]
    assert_equal [10_100, 10_330], M.removal_result(rows, 10_000)["removal_interval_ms"]
    [[sample(9900, pid: 1, birth: 99), sample(10_100, key: nil)],
     [sample(9900), sample(10_100, key: "wrong")],
     [sample(9900, key: nil), sample(10_100, key: nil)], [sample(9900)]].each do |bad|
      assert_raises(InvalidEvidence, bad.inspect) { M.removal_result(bad, 10_000) }
    end
  end

  def test_poll_gaps_and_slow_commands_cannot_hide_removal_latency
    assert_raises(InvalidEvidence) { M.removal_result([sample(9900), sample(10_500, key: nil)], 10_000) }
    assert_raises(InvalidEvidence) do
      M.removal_result([sample(9900), sample(10_100, key: nil, after_ms: 11_000)], 10_000)
    end
  end

  def test_watchdog_distinguishes_present_failure_from_unresolved_late_absence
    assert_raises(ObservedFailure) { M.removal_result([sample(14_900), sample(15_100)], 10_000) }
    assert_raises(InvalidEvidence) { M.removal_result([sample(14_900), sample(15_100, key: nil)], 10_000) }
    assert_raises(InvalidEvidence) { M.removal_result([sample(9900), sample(10_100)], 10_000) }
  end
end

class InstrumentationEvidenceTest < WearAcceptanceTest
  def instrument_output(code = 0, final: -1, stack: nil)
    common = "INSTRUMENTATION_STATUS: class=#{IDENTITY[0]}\nINSTRUMENTATION_STATUS: test=#{IDENTITY[1]}\n"
    failure = stack.nil? ? "" : "INSTRUMENTATION_STATUS: stack=#{stack}\n"
    "#{common}INSTRUMENTATION_STATUS_CODE: 1\n#{common}#{failure}INSTRUMENTATION_STATUS_CODE: #{code}\n" \
      "INSTRUMENTATION_CODE: #{final}\n"
  end

  def test_requires_exact_started_and_completed_method_and_final_code
    rows = M.instrumentation_results(instrument_output, Set[IDENTITY])
    assert_equal IDENTITY[1], rows.first["method"]
    [instrument_output.sub("INSTRUMENTATION_STATUS_CODE: 0", ""),
     instrument_output.sub("INSTRUMENTATION_STATUS_CODE: 1", ""), instrument_output(final: 0),
     instrument_output.gsub(IDENTITY[1], "differentMethod"), "OK (1 test)\nINSTRUMENTATION_CODE: -1\n"].each do |out|
      assert_raises(InvalidEvidence, out) { M.instrumentation_results(out, Set[IDENTITY]) }
    end
  end

  def test_skips_missing_methods_duplicate_completions_are_not_pass
    [-3, -4].each do |code|
      assert_raises(InvalidEvidence) { M.instrumentation_results(instrument_output(code), Set[IDENTITY]) }
    end
    assert_raises(InvalidEvidence) { M.instrumentation_results(instrument_output, Set[IDENTITY, [IDENTITY[0], "other"]]) }
    assert_raises(InvalidEvidence) { M.instrumentation_results(instrument_output * 2, Set[IDENTITY]) }
  end

  def test_actual_named_assertion_failure_is_fail
    ASSERTIONS.each do |type|
      out = instrument_output(-2, stack: type + ": expected a different value")
      assert_raises(ObservedFailure, type) { M.instrumentation_results(out, Set[IDENTITY]) }
    end
  end

  def test_execution_errors_are_inconclusive_even_with_assertion_stack
    [[-1, "java.lang.IllegalStateException: setup failed"], [-1, "java.lang.AssertionError: runner failed"],
     [2, "java.lang.AssertionError: unknown status"]].each do |code, stack|
      assert_raises(InvalidEvidence, stack) { M.instrumentation_results(instrument_output(code, stack: stack), Set[IDENTITY]) }
    end
  end

  def test_failure_code_requires_top_level_assertion_stack
    [nil, "", "java.lang.RuntimeException: setup failed",
     "java.lang.IllegalStateException: wrapper\nCaused by: java.lang.AssertionError: nested",
     "at org.junit.Assert.fail(Assert.java:89)", "java.lang.AssertionErrorExtra: unknown type"].each do |stack|
      assert_raises(InvalidEvidence, stack.inspect) do
        M.instrumentation_results(instrument_output(-2, stack: stack), Set[IDENTITY])
      end
    end
  end
end

class ArtifactEvidenceTest < WearAcceptanceTest
  def test_activity_observer_accepts_actual_equals_and_colon_but_not_empty_dump
    header = "ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)\n"
    ["=", ": "].each do |separator|
      raw = header + "  topResumedActivity#{separator}ActivityRecord{abc u0 pkg/.Activity t10}\n"
      assert_equal ["abc u0 pkg/.Activity t10"], M.resumed_activities(raw)
    end
    assert_raises(InvalidEvidence) { M.resumed_activities("") }
  end

  def test_duplicate_json_keys_rejected
    assert_raises(InvalidEvidence) { M.strict_json('{"status":"FAIL","status":"PASS"}') }
    assert_raises(InvalidEvidence) { M.strict_json("[]") }
    assert_raises(InvalidEvidence) { M.strict_json('{/*fake*/"status":"PASS"}') }
    assert_raises(InvalidEvidence) { M.strict_json('{"status":"P\ASS"}') }
    assert_raises(InvalidEvidence) { M.strict_json("{\"k\":\"\xff\"}".b) }
    assert_equal 'a"//b', M.strict_json('{"k":"a\"//b"}')["k"]
  end

  def test_missing_reordered_or_repeated_timed_sections_rejected
    good = "@@WEAR:before\n10.00 9.00\n@@WEAR:after\n10.01 9.00\n"
    names = %w[before after]
    assert_equal "10.00 9.00", A.parse_sections(good, names)["before"]
    [good.sub("@@WEAR:after", "@@WEAR:before"), "stale\n" + good, "", good.split("@@WEAR:after")[0],
     "@@WEAR:after\n10.01 9.00\n@@WEAR:before\n10.00 9.00\n"].each do |bad|
      assert_raises(InvalidEvidence, bad) { A.parse_sections(bad, names) }
    end
  end

  def test_nested_receipts_are_hashed_and_changed_bytes_detectable
    in_temp do |root|
      (root / "receipt.json").write("outer")
      (root / "nested").mkdir
      file = root / "nested/receipt.json"
      file.write("initial")
      before = A.artifact_inventory(root)
      refute_includes before, "receipt.json"
      assert_includes before, "nested/receipt.json"
      file.write("changed")
      refute_equal before, A.artifact_inventory(root)
    end
  end

  def test_archive_never_extracts_parent_paths_links_or_duplicate_files
    in_temp do |root|
      data = StringIO.new("".b)
      Gem::Package::TarWriter.new(data) do |tar|
        tar.add_file_simple("safe.txt", 0o600, 4) { |out| out.write("okay") }
        tar.add_file_simple("config.json ", 0o600, 2) { |out| out.write("{}") }
      end
      A.extract_artifacts(data.string, root)
      assert_equal "okay", (root / "safe.txt").binread
      refute (root / "config.json").exist?
      assert_equal "{}", (root / "config.json ").binread
      damaged = data.string.dup
      damaged.setbyte(100, damaged.getbyte(100) ^ 1)
      assert_raises(InvalidEvidence) { A.extract_artifacts(damaged, root / "damaged") }
      refute (root / "damaged/safe.txt").exist?
    end
    %w[parent absolute link duplicate].each do |kind|
      in_temp do |root|
        output = root / "extracted"
        output.mkdir
        escaped = root / "escape"
        data = StringIO.new("".b)
        Gem::Package::TarWriter.new(data) do |tar|
          case kind
          when "link"
            tar.add_symlink("link", escaped.to_s, 0o777)
          when "duplicate"
            2.times { tar.add_file_simple("duplicate", 0o600, 0) {} }
          else
            name = kind == "absolute" ? escaped.to_s : "../escape"
            tar.add_file_simple(name, 0o600, 0) {}
          end
        end
        assert_raises(InvalidEvidence, kind) { A.extract_artifacts(data.string, output) }
        refute escaped.exist?
        refute (output / "link").symlink?
      end
    end
  end
end

class IndependentInvocationTest < WearAcceptanceTest
  def test_failed_first_invocation_does_not_skip_remaining_fixtures_or_journeys
    calls = 0
    execute = proc do
      calls += 1
      raise ObservedFailure, "first assertion" if calls == 1
      raise InvalidEvidence, "second observation" if calls == 2

      {}
    end
    in_temp do |root|
      adb = Struct.new(:directory).new(root)
      detail = with_stubs(A, preflight: proc {}, verify_installed: proc {}, run_instrumentation: execute) do
        A.run_cell(adb, { "package" => PACKAGE }, M.cell_by_id("api36-192-ru-1.24"))
      end
      assert_equal 22, calls
      rows = detail.fetch("invocations")
      assert_equal A::UI_INVOCATIONS.to_a, rows.map { |row| row.fetch("selection") }
      assert_equal %w[FAIL BLOCKED] + ["PASS"] * 20, rows.map { |row| row.fetch("status") }
      assert_equal rows, JSON.parse((root / "invocations.json").read)["invocations"]
      status, reason = A.observation_verdict(detail)
      assert_equal "FAIL", status
      assert_includes reason, "first assertion"
    end
  end

  def test_partial_or_inconclusive_cell_cannot_be_overwritten_with_pass
    assert_equal "BLOCKED", A.observation_verdict("complete" => false).first
    detail = { "complete" => true, "invocations" => [
      { "status" => "BLOCKED", "selection" => "ambient:none", "reason" => "unsupported" }
    ] }
    status, reason = A.observation_verdict(detail)
    assert_equal "BLOCKED", status
    assert_includes reason, "unsupported"
    assert_equal "PASS", A.observation_verdict("complete" => true, "invocations" => [{ "status" => "PASS" }]).first
  end
end

class MutationEvidenceTest < WearAcceptanceTest
  def test_only_top_level_assertion_or_comparison_failures_credit_named_red
    ASSERTIONS.each do |exception|
      [true, false].each do |declared|
        test = REXML::Element.new("testcase")
        failure = test.add_element("failure", declared ? { "type" => exception } : {})
        failure.text = exception + ": expected value differs\nat org.junit.Assert.fail(Assert.java:89)"
        assert RunMutations.is_assertion_test_failure(test), [exception, declared].inspect
      end
    end
    rejected = ["", "java.lang.IllegalStateException: setup failed\nCaused by: java.lang.AssertionError: nested",
                "java.io.IOException: transport unavailable\nat org.junit.Assert.fail(Assert.java:89)",
                "at java.lang.AssertionError.fake(Stack.java:1)",
                "setup log mentions java.lang.AssertionError\njava.lang.AssertionError: later",
                "java.lang.AssertionErrorExtra: wrong type", "Caused by: java.lang.AssertionError: nested only"]
    rejected.each do |body|
      test = REXML::Element.new("testcase")
      test.add_element("failure").text = body
      refute RunMutations.is_assertion_test_failure(test), body.inspect
    end
    %w[wrong_type error skipped missing].each do |shape|
      test = REXML::Element.new("testcase")
      unless shape == "missing"
        type = shape == "wrong_type" ? "java.lang.RuntimeException" : "java.lang.AssertionError"
        test.add_element("failure", "type" => type).text = "java.lang.AssertionError: body cannot override explicit type"
      end
      test.add_element(shape) if %w[error skipped].include?(shape)
      refute RunMutations.is_assertion_test_failure(test), shape
    end
    grouped = REXML::Element.new("testcase")
    grouped.add_element("failure", "type" => "AssertionError").text = "first failed subtest"
    grouped.add_element("failure").text = "org.junit.ComparisonFailure: second failed subtest"
    assert RunMutations.is_assertion_test_failure(grouped)
    ["java.lang.AssertionError: assertion", "java.lang.IllegalStateException: setup"].permutation.each do |bodies|
      mixed = REXML::Element.new("testcase")
      bodies.each { |body| mixed.add_element("failure").text = body }
      refute RunMutations.is_assertion_test_failure(mixed), bodies.inspect
    end
  end
end

class DeathTrialTest < WearAcceptanceTest
  STATUS = "Name:\twear\nTgid:\t77\nPid:\t77\n" \
           "SigBlk:\t0000000080001204\nSigIgn:\t0000000000000001\nSigCgt:\t0000006e400084f8\n"
  STAT = "77 (wear process) " + (["S"] + ["0"] * 18 + ["8"]).join(" ")

  class FakeAdb
    PACKAGE = WearAcceptanceTest::PACKAGE
    InvalidEvidence = WearAcceptanceTest::InvalidEvidence

    attr_reader :directory, :calls, :events

    def initialize(directory, status: STATUS, stat: STAT, fail_signal: false)
      @directory = directory
      @status = status
      @stat = stat
      @fail_signal = fail_signal
      @calls = []
      @events = []
    end

    def shell(*args)
      calls << args
      case args
      when ["run-as", PACKAGE, "cat", "/proc/77/status"] then @status
      when ["run-as", PACKAGE, "cat", "/proc/77/stat"] then @stat
      when ["run-as", PACKAGE, "kill", "-15", "77"], ["run-as", PACKAGE, "kill", "-9", "77"]
        events << "kill"
        raise InvalidEvidence, "Recorded signal command was denied" if @fail_signal && args[3] == "-15"

        ""
      else
        raise Minitest::Assertion, "Unexpected fake shell command #{args.inspect}"
      end
    end

    def command(argv, binary:)
      expected = ["exec-out", "run-as", PACKAGE, "cat", "no_backup/synthetic_watch_snapshot"]
      raise Minitest::Assertion, "Unexpected cache read" unless argv == expected && binary

      "cache".b
    end

    def screenshot(name)
      raise Minitest::Assertion, "Unexpected screenshot" unless name == "after-removal.png"
    end
  end

  def simulated_trial(adb, api, *selection)
    readings = [sample(1100, pid: 77, birth: 8), sample(1200, pid: 77, birth: 8), sample(1300), sample(1400, key: nil)]
    background = proc do
      adb.events << "home"
      { "verified" => true }
    end
    stubs = { start_trial: proc { sample(1000, pid: 77, birth: 8) }, deadline: proc { 1400 },
              background_for_death: background, observe: proc { readings.shift || flunk("Unexpected poll") },
              sleep: proc {} }
    with_stubs(A, stubs) do
      A.death_trial(adb, { "package" => PACKAGE, "user" => 0 }, api, false, *selection)
    end
  end
end

class DeathPreparationTest < DeathTrialTest
  def test_background_dump_requires_home_and_target_stopped_nonvisible
    home = "com.google.android.wearable.app/com.google.android.clockwork.home.HomeActivity"
    target = PACKAGE + "/io.github.stslex.workeeper.wear.MainActivity"
    raw = <<~DUMP
      ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
        * Task{abc type=home}
          * Hist #0: ActivityRecord{aaa u0 #{home} t1}
            state=RESUMED delayedResume=false finishing=false
            mVisibleRequested=true mVisible=true mClientVisible=true
        * Task{def type=standard}
          * Hist #0: ActivityRecord{bbb u0 #{target} t2}
            state=STOPPED stopped=true delayedResume=false finishing=false
            mVisibleRequested=false mVisible=false mClientVisible=false
        topResumedActivity=ActivityRecord{aaa u0 #{home} t1}
    DUMP
    resolved = "priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true\n" + home
    [home, resolved].each do |value|
      assert_equal [target], M.background_activity_state(raw, PACKAGE, 0, value)["stopped_nonvisible_targets"]
    end
    ["#{home}\n#{home}", "unexpected metadata\n#{home}", "No activity found"].each do |bad|
      assert_raises(InvalidEvidence, bad) { M.background_activity_state(raw, PACKAGE, 0, bad) }
    end
    malformed = [
      raw.sub("topResumedActivity=ActivityRecord{aaa u0 #{home} t1}", "topResumedActivity=ActivityRecord{bbb u0 #{target} t2}"),
      raw.sub("state=STOPPED", "state=PAUSED"),
      raw.sub("mVisible=false", "mVisible=true"),
      raw.sub("mVisibleRequested=false", "mVisibleRequested=true"),
      raw.sub("Hist #0: ActivityRecord{bbb u0 #{target} t2}", "Hist #0: ActivityRecord{bbb u0 unrelated/.Other t2}"),
      raw.sub("      state=STOPPED", "    state=STOPPED"),
      raw.gsub("u0", "u10"), ""
    ]
    malformed.each do |bad|
      refute_equal raw, bad
      assert_raises(InvalidEvidence, bad) { M.background_activity_state(bad, PACKAGE, 0, home) }
    end
  end

  def test_background_transition_cannot_change_process_notification_or_deadline
    previous = sample(1000, pid: 77, birth: 8)
    current = sample(1200, pid: 77, birth: 8)
    M.validate_background_continuity(previous, current, 2000, 2000)
    [sample(1200, pid: 78, birth: 8), sample(1200, pid: 77, birth: 9), sample(1200, pid: 77, birth: 8, key: nil),
     sample(1200, pid: 77, birth: 8, key: KEY + "x"), sample(1200)].each do |bad|
      assert_raises(InvalidEvidence, bad.inspect) { M.validate_background_continuity(previous, bad, 2000, 2000) }
    end
    [1999, 2001, 1200].each do |changed|
      assert_raises(InvalidEvidence) { M.validate_background_continuity(previous, current, 2000, changed) }
    end
  end

  def test_death_trial_backgrounds_before_signalling_the_verified_process
    in_temp do |directory|
      adb = FakeAdb.new(directory)
      result = simulated_trial(adb, 36)
      assert_equal %w[home kill], adb.events
      assert_equal ["run-as", PACKAGE, "kill", "-9", "77"], adb.calls.last
      assert_equal({ "verified" => true }, result["background"])
      assert_equal 1200, result.dig("before_kill", "before_ms")
    end
  end
end

class OutputContainmentTest < WearAcceptanceTest
  def test_case_parent_link_refuses_manual_and_automated_writes
    %w[manual automated].each do |mode|
      in_temp do |root|
        cohort = root / "cohort"
        outside = root / "outside"
        (cohort / "cases").mkpath
        outside.mkdir
        evidence = root / "observation.txt"
        evidence.write("Recorded isolated observation")
        plan = manual_plan.merge("package" => PACKAGE)
        calls = []
        invoke = proc do
          if mode == "manual"
            A.main(manual_args(cohort, [evidence], status: "PASS", reason: "Observed"))
          else
            args = { cohort: cohort, serial: "emulator-5554", adb: "/fake/adb" }
            A.run_case(args, plan, CASE_ID) do |_adb|
              calls << true
              {}
            end
          end
        end
        stubs = { validate_plan: proc { plan }, source_identity: proc { plan.fetch("source") },
                  verify_installed: proc {} }
        with_stubs(A, stubs) do
          capture_io { invoke.call }
          receipt = JSON.parse((cohort / "cases" / CASE_ID / "receipt.json").read)
          assert_equal "PASS", receipt.fetch("status"), mode
          assert_equal [true], calls if mode == "automated"
          cohort = root / "linked-cohort"
          (cohort / "cases").mkpath
          (cohort / "cases/manual").make_symlink(outside)
          calls.clear
          assert_raises(InvalidEvidence, mode) { invoke.call }
        end
        assert_empty calls
        assert_empty outside.children
        assert_equal "Recorded isolated observation", evidence.read
      end
    end
  end

  def test_inventory_rejects_file_and_directory_links_before_hashing
    %w[file directory].each do |kind|
      in_temp do |root|
        artifacts = root / "artifacts"
        outside = root / "outside"
        artifacts.mkdir
        outside.mkdir
        witness = outside / "evidence.txt"
        witness.write("External bytes must not be read as cohort evidence")
        (artifacts / "linked").make_symlink(kind == "file" ? witness : outside)
        with_stubs(A, sha256: proc { flunk("An external artifact was read") }) do
          assert_raises(InvalidEvidence, kind) { A.artifact_inventory(artifacts) }
        end
        assert_equal "External bytes must not be read as cohort evidence", witness.read
      end
    end
  end

  def test_existing_json_temporary_link_cannot_overwrite_external_file
    in_temp do |root|
      report = root / "report.json"
      A.write_json(report, "status" => "BLOCKED")
      previous = report.binread
      outside = root / "outside.txt"
      outside.write("Preserve this external file")
      (root / "report.json.tmp").make_symlink(outside)
      assert_raises(InvalidEvidence) { A.write_json(report, "status" => "PASS") }
      assert_equal "Preserve this external file", outside.read
      assert_equal previous, report.binread
    end
  end
end

class LocaleSetupTest < WearAcceptanceTest
  DECLARATION = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>"
  GET_LOCALE = %w[shell settings --user 0 get system system_locales].freeze
  PUT_LOCALE = %w[shell settings --user 0 put system system_locales ru-RU].freeze
  PERSISTED = %w[exec-out abx2xml /data/system/users/0/settings_system.xml -].freeze

  def run_setup(setting: "en-US", prop: "en-US", effective: "en-rUS", persisted: ["ru-RU"],
                user: "0", after_effective: nil, final_setting: nil, clock: nil, blocked: false)
    @commands = []
    @state = { setting: setting, prop: prop, effective: effective }
    run = proc do |argv|
      assert_equal ["/fake/adb", "-s", "emulator-5554"], argv.take(3).map(&:to_s)
      parts = argv.drop(3)
      @commands << parts
      flunk "Unbounded setup retries" if @commands.size > 80
      case parts
      when %w[shell getprop ro.build.version.sdk] then "30"
      when %w[shell am get-current-user] then user
      when %w[shell getprop persist.sys.locale] then @state[:prop]
      when GET_LOCALE
        final_setting && @commands.include?(%w[shell start]) ? final_setting : @state[:setting]
      when %w[shell am get-config]
        "config: #{@state[:effective]}-ldltr-sw192dp-w192dp-h192dp-small-round-v30\n"
      when %w[shell setprop persist.sys.locale ru-RU]
        @state[:prop] = parts.fetch(3)
        ""
      when PUT_LOCALE
        @state[:setting] = parts.fetch(7)
        ""
      when PERSISTED
        value = persisted.length > 1 ? persisted.shift : persisted.first
        DECLARATION + %(<settings version="213"><setting id="12" name="system_locales" value="#{value}" /></settings>) +
          "<namespaceHashes />"
      when %w[shell start]
        @state[:effective] = after_effective || { "en-US" => "en-rUS", "ru-RU" => "ru-rRU" }.fetch(@state[:setting])
        ""
      when %w[shell pm path android] then "package:/system/framework/framework-res.apk"
      when %w[shell dumpsys battery] then "AC powered: false\nUSB powered: false\nWireless powered: false\n"
      when %w[shell settings get system screen_off_timeout] then "120000"
      else ""
      end
    end
    stubs = { run: run, sleep: proc {} }
    stubs[:monotonic] = proc { clock.shift || flunk("Unexpected clock read") } if clock
    in_temp do |root|
      output = root / "setup.json"
      args = %w[--adb /fake/adb --serial emulator-5554 --locale ru --scale 1.24 --output] + [output.to_s]
      with_stubs(C, stubs) do
        capture_io do
          if blocked
            assert_raises(RuntimeError) { C.main(args) }
          else
            C.main(args)
          end
        end
      end
      assert_equal(blocked ? "BLOCKED" : "CONFIGURED_NOT_VERIFIED", JSON.parse(output.read).fetch("status"))
    end
  end

  def test_user_locale_is_corrected_even_when_property_matches
    run_setup(prop: "ru-RU")
    assert_equal "ru-RU", @state[:setting]
    assert_equal "ru-rRU", @state[:effective]
    assert_includes @commands, %w[shell stop]
  end

  def test_framework_restart_waits_for_committed_settings_locale
    run_setup(persisted: %w[en-US ru-RU])
    reads = @commands.each_index.select { |index| @commands[index].take(2) == %w[exec-out abx2xml] }
    assert_equal 2, reads.length
    assert_operator reads.last, :<, @commands.index(%w[shell stop])
    assert_operator @commands.index(PUT_LOCALE), :<, reads.first
  end

  def test_uncommitted_locale_never_stops_the_framework
    run_setup(persisted: ["en-US"], clock: [0, 91], blocked: true)
    assert_includes @commands, PERSISTED
    refute_includes @commands, %w[shell stop]
  end

  def test_wrong_effective_locale_after_restart_cannot_be_configured
    run_setup(after_effective: "en-rUS", clock: [0, 0, 91], blocked: true)
    assert_includes @commands, %w[shell start]
  end

  def test_nonzero_user_is_rejected_before_locale_mutations
    run_setup(user: "10", blocked: true)
    refute @commands.any? { |cmd| cmd.take(2) == %w[shell setprop] || cmd == %w[shell stop] || cmd == PUT_LOCALE }
  end

  def test_matching_user_property_and_effective_locale_do_not_restart
    run_setup(setting: "ru-RU", prop: "ru-RU", effective: "ru-rRU")
    refute_includes @commands, %w[shell stop]
    refute_includes @commands, ["root"]
  end

  def test_persisted_locale_accepts_observed_fragment_and_optional_namespace
    suffixes = ["", '<namespaceHashes><namespaceHash namespace="runtime" hash="123" /></namespaceHashes>']
    %w[en-US ru-RU].product(suffixes).each do |value, suffix|
      xml = DECLARATION + "\n" +
            %(<settings version="213"><setting id="42" name="system_locales" value="#{value}" package="android" /></settings>) +
            suffix
      assert_equal value, C.persisted_locale(xml)
    end
  rescue RuntimeError => e
    flunk "Valid persisted locale was rejected: #{e.message}"
  end

  def test_persisted_locale_rejects_ambiguous_or_nonplain_values
    entry = '<setting name="system_locales" value="ru-RU" />'
    root = '<settings version="213">' + entry + "</settings>"
    bodies = [
      root + root, root + "<namespaceHashes /><namespaceHashes />", "<namespaceHashes />" + root,
      root + "unparsed tail", root.sub(entry, entry + entry), root.sub(entry, ""),
      root.sub(entry, "<nested>#{entry}</nested>"),
      root.sub("version=", 'xmlns:z="urn:other" z:version='),
      root.sub("name=", 'xmlns:z="urn:other" z:name='),
      root.sub("value=", 'xmlns:z="urn:other" z:value='),
      root.sub('value="ru-RU"', 'valueBase64="cnUtUlU="'),
      root.sub('value="ru-RU"', 'value="ru-RU" valueBase64="cnUtUlU="'),
      root.sub('value="ru-RU"', 'value="de-DE"'), root.sub('version="213"', 'version="invalid"'),
      root.sub("</settings>", ""), "<!DOCTYPE settings>" + root
    ]
    ([root] + bodies.map { |body| DECLARATION + body }).each do |xml|
      assert_raises(RuntimeError, xml) { C.persisted_locale(xml) }
    end
  end

  def test_effective_locale_requires_one_exact_matching_config
    ru = "config: mcc250-mnc01-ru-rRU-ldltr-sw192dp-round-v30\n"
    en = "config: en-rUS-ldltr-sw192dp-round-v30\n"
    assert C.locale_configuration_matches(ru, "ru-RU")
    assert C.locale_configuration_matches(en, "en-US")
    [en, ru * 2, ru + en, "metadata ru-rRU\n", ru.sub("config:", "configuration:")].each do |raw|
      refute C.locale_configuration_matches(raw, "ru-RU"), raw
    end
    assert C.locale_needs_reload("en-US", "ru-RU", ru, "ru-RU")
    assert C.locale_needs_reload("ru-RU", "en-US", ru, "ru-RU")
    assert C.locale_needs_reload("ru-RU", "ru-RU", en, "ru-RU")
    refute C.locale_needs_reload("ru-RU", "ru-RU", ru, "ru-RU")
  end

  def test_final_setting_drift_is_not_reported_as_configured
    run_setup(final_setting: "en-US", blocked: true)
    assert_includes @commands, %w[shell start]
  end
end

class ManualRegistrationTest < WearAcceptanceTest
  def invoke(cohort, files)
    plan = manual_plan
    with_stubs(A, validate_plan: proc { plan }) do
      A.main(manual_args(cohort, files))
    end
  end

  def snapshot(directory)
    directory.glob("**/*").select(&:file?).to_h { |path| [path.relative_path_from(directory).to_s, path.binread] }
  end

  def with_path_hook(name, hook)
    original = Pathname.instance_method(name)
    Pathname.send(:define_method, name) do |*args, &block|
      hook.call(self, *args) { original.bind(self).call(*args, &block) }
    end
    begin
      yield
    ensure
      Pathname.send(:define_method, name, original)
    end
  end

  def test_invalid_later_attachment_leaves_no_partial_case
    %w[empty missing unreadable became_empty].each do |kind|
      in_temp do |root|
        cohort = root / "cohort"
        cohort.mkdir
        first = root / "first.txt"
        last = root / "last.txt"
        first.write("Keep the first source artifact")
        last.binwrite(kind == "empty" ? "".b : "unreadable".b) unless kind == "missing"
        intercepted = false
        read = proc do |path, &original|
          if path == last && %w[unreadable became_empty].include?(kind)
            intercepted = true
            raise Errno::EACCES, "Cannot read this attachment" if kind == "unreadable"

            "".b
          else
            original.call
          end
        end
        with_path_hook(:binread, read) do
          assert_raises(InvalidEvidence, SystemCallError, IOError, kind) { invoke(cohort, [first, last]) }
        end
        assert intercepted, kind if %w[unreadable became_empty].include?(kind)
        refute (cohort / "cases").exist?, kind
        refute (cohort / "manual-attempts").exist?, kind
        assert_equal "Keep the first source artifact", first.read
      end
    end
  end

  def test_valid_manual_artifacts_preserve_bytes_and_existing_case
    in_temp do |root|
      cohort = root / "cohort"
      cohort.mkdir
      first = root / "first.txt"
      second = root / "second.bin"
      first.binwrite("Observed text\n")
      second.binwrite((0..255).to_a.pack("C*"))
      invoke(cohort, [first, second])
      destination = cohort / "cases" / CASE_ID
      receipt = destination / "receipt.json"
      assert receipt.file?
      assert_equal "BLOCKED", JSON.parse(receipt.read).fetch("status")
      assert_equal first.binread, (destination / "operator-00-first.txt").binread
      assert_equal second.binread, (destination / "operator-01-second.bin").binread
      before = snapshot(destination)
      assert_raises(Errno::EEXIST) { invoke(cohort, [first, second]) }
      assert_equal before, snapshot(destination)
    end
  end

  def test_changed_attachment_after_preflight_cannot_publish_a_receipt
    in_temp do |root|
      cohort = root / "cohort"
      cohort.mkdir
      evidence = root / "evidence.txt"
      evidence.binwrite("expected")
      reads = 0
      read = proc do |path, &original|
        reads += 1 if path == evidence
        path == evidence && reads > 1 ? "replaced".b : original.call
      end
      with_path_hook(:binread, read) do
        assert_raises(InvalidEvidence) { invoke(cohort, [evidence]) }
      end
      assert_operator reads, :>=, 2
      destination = cohort / "cases" / CASE_ID
      refute destination.exist?
      refute (destination / "receipt.json").exist?
      refute (destination / "operator-00-evidence.txt").exist?
      assert_equal "expected", evidence.binread
      attempts = (cohort / "manual-attempts").children
      assert_equal 1, attempts.size
      invoke(cohort, [evidence])
      assert (destination / "receipt.json").file?
      assert attempts.first.directory?
    end
  end

  def test_late_manual_io_failures_preserve_attempt_and_allow_retry
    %w[copy receipt publish].each do |fault|
      in_temp do |root|
        cohort = root / "cohort"
        cohort.mkdir
        first = root / "first.txt"
        last = root / "last.txt"
        first.binwrite("first evidence")
        last.binwrite("last evidence")
        destination = cohort / "cases" / CASE_ID
        write_json = A.method(:write_json)
        write = proc do |path, _bytes, &original|
          raise IOError, "Injected copy failure" if fault == "copy" && path.basename.to_s == "operator-01-last.txt"

          original.call
        end
        json = proc do |path, value|
          if path.basename.to_s == "receipt.json"
            refute destination.exist?, "Only the complete bundle may become a case"
            raise IOError, "Injected receipt failure" if fault == "receipt"
          end
          write_json.call(path, value)
        end
        rename = proc do |_path, target, &original|
          raise IOError, "Injected publish failure" if fault == "publish" && Pathname(target) == destination

          original.call
        end
        with_path_hook(:binwrite, write) do
          with_path_hook(:rename, rename) do
            with_stubs(A, write_json: json) do
              error = assert_raises(IOError, fault) { invoke(cohort, [first, last]) }
              assert_equal "Injected #{fault} failure", error.message
            end
          end
        end
        refute destination.exist?, fault
        attempts = (cohort / "manual-attempts").children
        assert_equal 1, attempts.size, fault
        before = snapshot(attempts.first)
        assert_equal "first evidence", before.fetch("operator-00-first.txt"), fault
        invoke(cohort, [first, last])
        assert (destination / "receipt.json").file?, fault
        assert_equal before, snapshot(attempts.first), fault
      end
    end
  end

  def test_manual_publication_refuses_a_new_empty_case
    in_temp do |root|
      cohort = root / "cohort"
      cohort.mkdir
      evidence = root / "evidence.txt"
      evidence.binwrite("observed")
      destination = cohort / "cases" / CASE_ID
      write_json = A.method(:write_json)
      json = proc do |path, value|
        result = write_json.call(path, value)
        destination.mkpath if path.basename.to_s == "receipt.json"
        result
      end
      with_stubs(A, write_json: json) do
        assert_raises(Errno::EEXIST) { invoke(cohort, [evidence]) }
      end
      assert_empty destination.children
      assert_equal 1, (cohort / "manual-attempts").glob("*/receipt.json").size
    end
  end

  def test_report_keeps_unpublished_manual_attempts_visible
    in_temp do |cohort|
      attempt = cohort / "manual-attempts/manual--api36--system-tile-failed"
      attempt.mkpath
      (attempt / "receipt.json").write('{"status":"PASS"}')
      plan = manual_plan.merge("expected" => M.expected_inventory)
      result = with_stubs(A, validate_plan: proc { plan }) { A.report(cohort) }
      assert_equal [attempt.relative_path_from(cohort).to_s], result["unpublished_manual_attempts"]
      assert_equal({}, result["cases"])
      assert_equal "BLOCKED", result["status"]
    end
  end
end

class DeathSignalTest < DeathTrialTest
  def invoke_cli(api, scenario: "death-fresh", selected: nil)
    in_temp do |cohort|
      args = ["run-lifecycle", "--cohort", cohort.to_s, "--api", api.to_s, "--scenario", scenario,
              "--repetition", "1", "--serial", "emulator-test", "--adb", "/fake/adb"]
      args += ["--death-signal", selected] if selected
      death_calls = []
      runner = proc do |_args, _plan, _case_id, &operation|
        flunk("An invalid signal reached case creation") if selected == "term-default" && (api != 30 || scenario == "retention")
        operation.call("fake")
      end
      death = proc do |*params|
        death_calls << params
        {}
      end
      with_stubs(A, validate_plan: proc { {} }, run_case: runner, death_trial: death) do
        A.main(args)
      end
      assert_equal 1, death_calls.size
      death_calls.first
    end
  end

  def signal(adb, api, backend)
    A.signal_process_death(adb, { "package" => PACKAGE }, sample(1000, pid: 77, birth: 8), api, backend)
  end

  def test_cli_defaults_to_kill_and_forwards_explicit_term
    [[30, nil, "kill"], [36, nil, "kill"], [30, "term-default", "term-default"]].each do |api, selected, expected|
      assert_equal ["fake", {}, api, false, expected], invoke_cli(api, selected: selected)
    end
  end

  def test_term_is_rejected_for_wrong_api_or_retention_before_case_creation
    assert_raises(OptionParser::InvalidArgument) { invoke_cli(30, selected: "term") }
    [[36, "death-fresh"], [30, "retention"]].each do |api, scenario|
      assert_raises(InvalidEvidence) { invoke_cli(api, scenario: scenario, selected: "term-default") }
    end
    assert_raises(InvalidEvidence) { A.validate_death_signal(30, "death-fresh", "unexpected") }
    with_stubs(A, start_trial: proc { flunk("Invalid backend reached device setup") }) do
      assert_raises(InvalidEvidence) { A.death_trial(nil, {}, 36, false, "term-default") }
    end
  end

  def test_default_disposition_is_preserved_as_explicit_backend_evidence
    in_temp do |directory|
      adb = FakeAdb.new(directory)
      record = signal(adb, 30, "term-default")
      assert_equal [["run-as", PACKAGE, "cat", "/proc/77/status"],
                    ["run-as", PACKAGE, "cat", "/proc/77/stat"],
                    ["run-as", PACKAGE, "kill", "-15", "77"]], adb.calls
      assert_equal 15, record["signal"]
      assert_equal "RUN_AS_SIGTERM_DEFAULT_DISPOSITION", record["backend"]
      assert_equal true, record.dig("disposition", "default_disposition_observed")
      assert_equal "SIGNAL_COMMAND_RETURNED_SUCCESS_NOT_DEATH_PROOF", record["status"]
      assert_equal JSON.parse((directory / "signal-backend.json").read), record
    end
  rescue InvalidEvidence => e
    flunk "Valid default SIGTERM disposition was rejected: #{e.message}"
  end

  def test_caught_ignored_or_blocked_term_never_reaches_signal
    [["0000006e400084f8", "0000006e4000c4f8"],
     ["SigIgn:\t0000000000000001", "SigIgn:\t0000000000004001"],
     ["SigBlk:\t0000000080001204", "SigBlk:\t0000000080005204"]].each do |original, replacement|
      in_temp do |directory|
        adb = FakeAdb.new(directory, status: STATUS.sub(original, replacement))
        assert_raises(InvalidEvidence, replacement) { signal(adb, 30, "term-default") }
        assert_equal [["run-as", PACKAGE, "cat", "/proc/77/status"]], adb.calls
      end
    end
  end

  def test_wrong_identity_or_corrupt_status_is_inconclusive
    [STATUS + "Pid:\t77\n", STATUS.sub("Pid:\t77", "Pid:\t78"), STATUS.sub("Tgid:\t77", "Tgid:\t78"),
     STATUS.sub("0000006e400084f8", "84f8"), STATUS.sub("0000006e400084f8", "0000006e400084fg"),
     STATUS.chomp, STATUS.sub("SigIgn:\t0000000000000001\n", "")].each do |raw|
      assert_raises(InvalidEvidence, raw.inspect) { A.default_term_disposition(raw, 77) }
    end
  end

  def test_birth_reuse_prevents_either_signal_backend
    %w[kill term-default].each do |backend|
      in_temp do |directory|
        adb = FakeAdb.new(directory, stat: STAT.chop + "9")
        assert_raises(InvalidEvidence, backend) { signal(adb, 30, backend) }
        refute adb.calls.any? { |call| call[2] == "kill" }
      end
    end
  end

  def test_signal_error_has_no_second_signal_or_fallback
    in_temp do |directory|
      adb = FakeAdb.new(directory, fail_signal: true)
      assert_raises(InvalidEvidence) { signal(adb, 30, "term-default") }
      assert_equal ["-15"], adb.calls.select { |args| args[2] == "kill" }.map { |args| args[3] }
      assert_equal "PRECONDITIONS_VALIDATED_SIGNAL_NOT_YET_SENT",
                   JSON.parse((directory / "signal-backend.json").read)["status"]
    end
  end

  def test_sigkill_remains_default_without_term_disposition_reads
    [30, 36].each do |api|
      in_temp do |directory|
        adb = FakeAdb.new(directory)
        record = signal(adb, api, "kill")
        assert_equal [["run-as", PACKAGE, "cat", "/proc/77/stat"], ["run-as", PACKAGE, "kill", "-9", "77"]], adb.calls
        assert_equal ["RUN_AS_SIGKILL", 9], [record["backend"], record["signal"]]
        refute_includes record, "disposition"
      end
    end
  end

  def test_explicit_term_trial_keeps_background_and_removal_oracles
    in_temp do |directory|
      adb = FakeAdb.new(directory)
      result = simulated_trial(adb, 30, "term-default")
      assert_equal "RUN_AS_SIGTERM_DEFAULT_DISPOSITION", result.dig("signal_backend", "backend")
      assert_equal ["run-as", PACKAGE, "kill", "-15", "77"], adb.calls.last
      assert_equal %w[home kill], adb.events
      assert_equal({ "verified" => true }, result["background"])
      assert_equal 1400, result.dig("removal", "first_absent", "before_ms")
      assert_equal 10, result.dig("removal", "clock_precision_ms")
    end
  end
end
