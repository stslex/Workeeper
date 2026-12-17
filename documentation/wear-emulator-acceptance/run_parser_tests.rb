#!/usr/bin/env ruby
# SPDX-License-Identifier: GPL-3.0-only
require "minitest"
require "optparse"
require "pathname"
require "rexml/document"

# Gradle and the mutation controls depend on these exact test IDs.
EXPECTED_TESTS = [
  "test_acceptance.ArtifactEvidenceTest.test_activity_observer_accepts_actual_equals_and_colon_but_not_empty_dump",
  "test_acceptance.ArtifactEvidenceTest.test_archive_never_extracts_parent_paths_links_or_duplicate_files",
  "test_acceptance.ArtifactEvidenceTest.test_duplicate_json_keys_rejected",
  "test_acceptance.ArtifactEvidenceTest.test_missing_reordered_or_repeated_timed_sections_rejected",
  "test_acceptance.ArtifactEvidenceTest.test_nested_receipts_are_hashed_and_changed_bytes_detectable",
  "test_acceptance.DeathPreparationTest.test_background_dump_requires_home_and_target_stopped_nonvisible",
  "test_acceptance.DeathPreparationTest.test_background_transition_cannot_change_process_notification_or_deadline",
  "test_acceptance.DeathPreparationTest.test_death_trial_backgrounds_before_signalling_the_verified_process",
  "test_acceptance.DeathSignalTest.test_birth_reuse_prevents_either_signal_backend",
  "test_acceptance.DeathSignalTest.test_caught_ignored_or_blocked_term_never_reaches_signal",
  "test_acceptance.DeathSignalTest.test_cli_defaults_to_kill_and_forwards_explicit_term",
  "test_acceptance.DeathSignalTest.test_default_disposition_is_preserved_as_explicit_backend_evidence",
  "test_acceptance.DeathSignalTest.test_explicit_term_trial_keeps_background_and_removal_oracles",
  "test_acceptance.DeathSignalTest.test_sigkill_remains_default_without_term_disposition_reads",
  "test_acceptance.DeathSignalTest.test_signal_error_has_no_second_signal_or_fallback",
  "test_acceptance.DeathSignalTest.test_term_is_rejected_for_wrong_api_or_retention_before_case_creation",
  "test_acceptance.DeathSignalTest.test_wrong_identity_or_corrupt_status_is_inconclusive",
  "test_acceptance.IndependentInvocationTest.test_failed_first_invocation_does_not_skip_remaining_fixtures_or_journeys",
  "test_acceptance.IndependentInvocationTest.test_partial_or_inconclusive_cell_cannot_be_overwritten_with_pass",
  "test_acceptance.InstrumentationEvidenceTest.test_actual_named_assertion_failure_is_fail",
  "test_acceptance.InstrumentationEvidenceTest.test_execution_errors_are_inconclusive_even_with_assertion_stack",
  "test_acceptance.InstrumentationEvidenceTest.test_failure_code_requires_top_level_assertion_stack",
  "test_acceptance.InstrumentationEvidenceTest.test_requires_exact_started_and_completed_method_and_final_code",
  "test_acceptance.InstrumentationEvidenceTest.test_skips_missing_methods_duplicate_completions_are_not_pass",
  "test_acceptance.LocaleSetupTest.test_effective_locale_requires_one_exact_matching_config",
  "test_acceptance.LocaleSetupTest.test_final_setting_drift_is_not_reported_as_configured",
  "test_acceptance.LocaleSetupTest.test_framework_restart_waits_for_committed_settings_locale",
  "test_acceptance.LocaleSetupTest.test_matching_user_property_and_effective_locale_do_not_restart",
  "test_acceptance.LocaleSetupTest.test_nonzero_user_is_rejected_before_locale_mutations",
  "test_acceptance.LocaleSetupTest.test_persisted_locale_accepts_observed_fragment_and_optional_namespace",
  "test_acceptance.LocaleSetupTest.test_persisted_locale_rejects_ambiguous_or_nonplain_values",
  "test_acceptance.LocaleSetupTest.test_uncommitted_locale_never_stops_the_framework",
  "test_acceptance.LocaleSetupTest.test_user_locale_is_corrected_even_when_property_matches",
  "test_acceptance.LocaleSetupTest.test_wrong_effective_locale_after_restart_cannot_be_configured",
  "test_acceptance.ManualRegistrationTest.test_changed_attachment_after_preflight_cannot_publish_a_receipt",
  "test_acceptance.ManualRegistrationTest.test_invalid_later_attachment_leaves_no_partial_case",
  "test_acceptance.ManualRegistrationTest.test_late_manual_io_failures_preserve_attempt_and_allow_retry",
  "test_acceptance.ManualRegistrationTest.test_manual_publication_refuses_a_new_empty_case",
  "test_acceptance.ManualRegistrationTest.test_report_keeps_unpublished_manual_attempts_visible",
  "test_acceptance.ManualRegistrationTest.test_valid_manual_artifacts_preserve_bytes_and_existing_case",
  "test_acceptance.MatrixEvidenceTest.test_all_required_lifecycle_and_manual_rows_remain_required",
  "test_acceptance.MatrixEvidenceTest.test_config_uses_actual_resources_and_rejects_matrix_drift",
  "test_acceptance.MatrixEvidenceTest.test_matrix_has_exact_sixteen_unique_cells",
  "test_acceptance.MatrixEvidenceTest.test_passive_trials_require_measured_integer_fifteen_second_timeout",
  "test_acceptance.MatrixEvidenceTest.test_ui_receipt_rejects_stale_token_wrong_method_or_preview_claim",
  "test_acceptance.MatrixEvidenceTest.test_unknown_na_or_skipped_rows_cannot_turn_into_green",
  "test_acceptance.MonotonicEvidenceTest.test_calibration_rejects_missing_stale_or_incompatible_clock",
  "test_acceptance.MonotonicEvidenceTest.test_elapsed_clock_requires_raw_centisecond_pair",
  "test_acceptance.MonotonicEvidenceTest.test_pid_starttime_parser_handles_spaces_and_parentheses",
  "test_acceptance.MonotonicEvidenceTest.test_poll_gaps_and_slow_commands_cannot_hide_removal_latency",
  "test_acceptance.MonotonicEvidenceTest.test_reboot_stale_time_and_partial_process_identity_are_inconclusive",
  "test_acceptance.MonotonicEvidenceTest.test_removal_before_deadline_is_failure_with_centisecond_precision",
  "test_acceptance.MonotonicEvidenceTest.test_removal_has_a_real_bracket_and_no_live_app",
  "test_acceptance.MonotonicEvidenceTest.test_removal_watchdog_requires_quantized_upper_bound",
  "test_acceptance.MonotonicEvidenceTest.test_retention_cannot_catch_up_after_stall_or_late_refresh",
  "test_acceptance.MonotonicEvidenceTest.test_retention_observer_rejects_more_than_500ms_but_keeps_refresh_budget",
  "test_acceptance.MonotonicEvidenceTest.test_watchdog_distinguishes_present_failure_from_unresolved_late_absence",
  "test_acceptance.MutationEvidenceTest.test_only_top_level_assertion_or_comparison_failures_credit_named_red",
  "test_acceptance.NotificationEvidenceTest.test_api30_user_all_list_and_colon_record_preserve_exact_target_identity",
  "test_acceptance.NotificationEvidenceTest.test_empty_success_differs_from_malformed_or_failed_list",
  "test_acceptance.NotificationEvidenceTest.test_reads_actual_long_dump_format_and_rejects_missing_duplicate_or_wrong_key",
  "test_acceptance.NotificationEvidenceTest.test_selects_exact_user_package_id_and_null_tag",
  "test_acceptance.OutputContainmentTest.test_case_parent_link_refuses_manual_and_automated_writes",
  "test_acceptance.OutputContainmentTest.test_existing_json_temporary_link_cannot_overwrite_external_file",
  "test_acceptance.OutputContainmentTest.test_inventory_rejects_file_and_directory_links_before_hashing",
].freeze

module RunParserTests
  extend self

  def discover
    Minitest.seed = 0 if Minitest.respond_to?(:seed=)
    Dir[File.join(__dir__, "test_*.rb")].sort.each { |file| require file }
    tests = Minitest::Runnable.runnables.flat_map do |klass|
      klass.runnable_methods.map do |name|
        file = File.basename(klass.instance_method(name).source_location.first, ".rb")
        ["#{file}.#{klass.name}.#{name}", klass, name]
      end
    end.sort_by(&:first)
    found = tests.map(&:first)
    unless found == EXPECTED_TESTS.sort
      abort "Parser suite identity mismatch: missing=#{EXPECTED_TESTS - found} extra=#{found - EXPECTED_TESTS} " \
            "discovered=#{found.size} expected=#{EXPECTED_TESTS.size}. Update EXPECTED_TESTS deliberately."
    end
    tests
  end

  def run(output)
    tests = discover
    document = REXML::Document.new
    document << REXML::XMLDecl.new("1.0", "UTF-8")
    suite = document.add_element("testsuite", "name" => "WearAcceptanceParser")
    counts = { "failure" => 0, "error" => 0, "skipped" => 0 }
    passed = []
    tests.each do |id, klass, name|
      result = klass.new(name).run
      node = suite.add_element("testcase", "classname" => id.rpartition(".").first, "name" => name,
                               "time" => result.time.to_s)
      result.failures.each do |failure|
        kind = case failure
               when Minitest::Skip then "skipped"
               when Minitest::UnexpectedError then "error"
               else "failure"
               end
        counts[kind] += 1
        detail = "#{id}\n#{failure.message}\n#{Array(failure.backtrace).join("\n")}"
        warn detail
        type = kind == "failure" ? "AssertionError" : kind
        node.add_element(kind, "type" => type).text = detail.encode("UTF-8", invalid: :replace, undef: :replace)
                                                          .gsub(/[\x00-\x08\x0B\x0C\x0E-\x1F\uFFFE\uFFFF]/, "?")
      end
      passed << id if result.passed?
      puts "#{id} ... #{result.passed? ? 'ok' : 'unproven'}"
    end
    suite.add_attributes("tests" => tests.size.to_s, "failures" => counts["failure"].to_s,
                         "errors" => counts["error"].to_s, "skipped" => counts["skipped"].to_s)
    output.dirname.mkpath
    output.open("w") { |file| document.write(file) }
    unproven = EXPECTED_TESTS - passed
    warn "Parser suite left #{unproven.size} expected test(s) without a passing testcase: #{unproven}" unless unproven.empty?
    unproven.empty? && counts.values.all?(&:zero?)
  end
end

if $PROGRAM_NAME == __FILE__
  output = nil
  options = OptionParser.new do |parser|
    parser.on("--output FILE") { |path| output = Pathname(path) }
  end
  options.parse!(ARGV)
  abort options.to_s unless output && ARGV.empty?
  exit RunParserTests.run(output)
end
