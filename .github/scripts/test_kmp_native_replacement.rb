# frozen_string_literal: true

require_relative "ios_test_support"
require "ios_replacement_crashes"

class CrashEvidenceTest < IosEvidenceTest
  Runner = IosReplacementCrashes

  def unique
    SecureRandom.uuid
  end

  def setup
    @tree = "a" * 40
    @bundle = "io.github.stslex.workeeper.dev"
    @nonce = unique
    @cases = {}
    PHASES.each_with_index do |(point, (phase, live, recovered)), index|
      device, owner, prior = unique, unique, unique
      before, *launches = (0..4).map do |offset|
        {
          "launch" => unique, "receipt" => unique, "pid" => 100 + 5 * index + offset,
          "source_tree" => @tree, "nonce" => @nonce, "udid" => device, "bundle" => @bundle,
          "container" => "/owned/#{device}/Application"
        }
      end
      before.merge!("owner" => owner, "prior_undo" => prior, "phase" => phase, "barrier" => point)
      @cases[point] = CHECKPOINTS.values.zip(launches).to_h.merge(
        "barrier" => before, "observed_pre_kill" => live, "observed_recovery" => recovered,
        "active_undo" => recovered == "B" ? owner : prior,
        "terminal" => recovered == "B" ? "RestoreSucceeded" : "RestoreFailed",
        "signal" => 9, "exit_observed" => true, "post_write_survived" => true,
        "late_write_present" => recovered == "A"
      )
    end
  end

  def verify(cases = @cases)
    Runner.validate_crash_cases(cases, @tree, @bundle, @nonce)
  end

  def test_all_four_process_kill_cases_are_required
    assert_equal PHASES, Runner::POINTS
    verify
    PHASES.each_key do |point|
      remaining = @cases.dup
      remaining.delete(point)
      rejects(/missing durable crash case/, point) { verify(remaining) }
    end
  end

  def test_interrupted_delivery_retains_b_and_the_followup_write
    verify
    [
      [{ "observed_pre_kill" => "A" }, /dataset differs from durable phase/],
      [{ "observed_recovery" => "A" }, /dataset differs from durable phase/],
      [{ "post_write_survived" => false }, /missing durable post-recovery write/],
      [{ "observed_recovery" => "A", "post_write_survived" => false }, /dataset differs from durable phase/],
      [{ "late_write_present" => true }, /late-write sentinel mismatch/]
    ].each do |changes, reason|
      changed = @cases.fetch("Delivered").merge(changes)
      rejects(reason, changes.inspect) { verify(@cases.merge("Delivered" => changed)) }
    end
  end

  def test_summary_launch_roles_match_each_external_checkpoint
    sample = @cases.fetch("Delivered")
    raw = scratch
    records = CHECKPOINTS.to_h do |stage, role|
      event = sample.fetch(role)
      payload = JSON.generate(event.merge("barrier" => "Admitted"))
      (raw / "#{event.fetch('launch')}-Admitted.json").binwrite(payload)
      [stage, {
        "launch" => event.fetch("launch"), "pid" => event.fetch("pid"),
        "admission_sha256" => Digest::SHA256.hexdigest(payload)
      }]
    end
    Runner.validate_relaunch_checkpoints(sample, raw, records)
    Runner.validate_relaunch_checkpoints(sample, raw, records.to_a.reverse.to_h)
    swapped = sample.merge("intermediate_launch" => sample["post_write"], "post_write" => sample["intermediate_launch"])
    rejects(/\Arecovery launch differs at post-acknowledgement\z/) do
      Runner.validate_relaunch_checkpoints(swapped, raw, records)
    end
    [
      ["pid", sample.dig("intermediate_launch", "pid"), /\Arecovery launch differs at post-write\z/],
      ["launch", unique, /\Arecovery launch differs at post-write\z/],
      ["admission_sha256", "0" * 64, /\Araw admission differs at post-write\z/]
    ].each do |field, value, reason|
      altered = records.merge("post-write" => records.fetch("post-write").merge(field => value))
      rejects(reason, field) { Runner.validate_relaunch_checkpoints(sample, raw, altered) }
    end
    records.delete("post-write")
    rejects(/\Amissing ordered relaunch checkpoints\z/) do
      Runner.validate_relaunch_checkpoints(sample, raw, records)
    end
  end

  def test_barrier_receipt_cannot_be_reused_for_normal_launch
    sample = @cases.fetch("Committed")
    sample["relaunch"]["receipt"] = sample.dig("barrier", "receipt")
    rejects(/duplicate receipt/) { verify }
  end

  def test_reused_pid_rejected_if_receipts_differ
    @cases["Renamed"]["post_write"]["pid"] = @cases.dig("Prepared", "barrier", "pid")
    rejects(/reused crash process/) { verify }
  end

  def test_sibling_revision_cannot_supply_a_recovery_result
    @cases["Prepared"]["relaunch"]["source_tree"] = "b" * 40
    rejects(/wrong crash source/) { verify }
  end

  def test_changed_post_launch_container_fails_even_with_same_bundle_and_nonce
    verify
    @cases["Committed"]["relaunch"]["container"] += "-moved"
    rejects(/\Adata-container path mismatch\z/) { verify }
  end

  def test_post_rename_prepared_needs_real_installed_b
    @cases["Renamed"]["observed_pre_kill"] = "A"
    rejects(/dataset differs/) { verify }
  end

  def test_pre_kill_sql_must_match_the_observed_barrier_and_the_case
    live = rows(["B"], @nonce)
    sample = @cases.fetch("Renamed").merge("live_rows_before_kill" => live)
    measured = { "barrier" => sample.fetch("barrier").dup, "live_rows" => live }
    Runner.validate_barrier_sample("Renamed", sample, measured, @nonce)
    measured["live_rows"] = rows(["A", "Late A"], @nonce)
    rejects(/barrier SQL rows differ/) { Runner.validate_barrier_sample("Renamed", sample, measured, @nonce) }
    measured["live_rows"] = live
    measured["barrier"]["pid"] += 1
    rejects(/barrier receipt differs/) { Runner.validate_barrier_sample("Renamed", sample, measured, @nonce) }
  end

  def test_warm_sample_can_have_a_new_receipt_in_the_same_serving_process
    live = rows(["B"], @nonce)
    serving = @cases.dig("Committed", "barrier").merge("barrier" => "Serving", "phase" => "B", "case_nonce" => unique)
    sample = { "barrier" => serving, "live_rows" => live }
    measured = { "barrier" => serving.merge("receipt" => unique), "live_rows" => live }
    Runner.validate_barrier_sample("Warm", sample, measured, @nonce)
    measured["barrier"]["launch"] = unique
    rejects(/barrier receipt differs/) { Runner.validate_barrier_sample("Warm", sample, measured, @nonce) }
  end

  def recovery(point, owner)
    sample = @cases.fetch(point)
    active = sample.fetch("active_undo")
    delivered = sample.fetch("relaunch").merge(
      "barrier" => "Delivered", "owner" => owner, "phase" => sample.fetch("terminal"), "prior_undo" => active
    )
    admissions = CHECKPOINTS.values.map do |role|
      { "barrier" => "Admitted", "launch" => sample.fetch(role).fetch("launch"), "prior_undo" => active }
    end
    sample.merge!(CHECKPOINTS.values.zip(admissions).to_h)
    sample.merge!("relaunch" => delivered, "terminal_owner" => owner)
    finalized = delivered.merge("barrier" => "Finalized", "receipt" => unique)
    [sample, delivered, finalized, admissions]
  end

  def test_delivered_owner_type_and_undo_must_agree_with_recovery_receipts
    sample, delivered, finalized, admissions = recovery("Prepared", unique)
    events = [delivered, finalized, *admissions]
    Runner.validate_recovery_observations(sample, events)
    %w[terminal_owner terminal active_undo].each do |key|
      rejects(/terminal differs from raw delivery/, key) do
        Runner.validate_recovery_observations(sample.merge(key => "altered"), events)
      end
    end
    %w[owner prior_undo].each do |key|
      prior = sample.fetch("barrier").fetch(key)
      replay = delivered.merge("owner" => prior)
      altered = sample.merge("relaunch" => replay, "terminal_owner" => prior)
      rejects(/compensation reused restore owner/, key) do
        Runner.validate_recovery_observations(altered, [replay, *admissions])
      end
    end
    admissions.first["prior_undo"] = sample.dig("barrier", "owner")
    rejects(/active undo differs from raw admission/) { Runner.validate_recovery_observations(sample, events) }
  end

  def test_only_initial_launch_may_run_the_fixture
    launches = %w[Fixture Normal Normal Normal Normal].map do |role|
      { "barrier" => "Launch", "launch" => unique, "phase" => role, "owner" => "", "prior_undo" => "" }
    end
    initial = launches.first.fetch("launch")
    Runner.validate_launches("Committed", initial, launches)
    launches.each_index do |index|
      altered = launches.dup
      altered[index] = launches[index].merge("phase" => index.zero? ? "Normal" : "Fixture")
      rejects(/wrong launch role/, index.to_s) { Runner.validate_launches("Committed", initial, altered) }
    end
  end

  def test_committed_finalization_and_delivery_must_share_an_outcome
    sample, delivered, finalized, admissions = recovery("Committed", @cases.dig("Committed", "barrier", "owner"))
    events = [delivered, *admissions]
    Runner.validate_recovery_observations(sample, [finalized, *events])
    %w[owner prior_undo phase launch pid].each do |key|
      altered = finalized.merge(key => "altered")
      rejects(/finalization differs from raw delivery/, key) do
        Runner.validate_recovery_observations(sample, [altered, *events])
      end
    end
    sample["barrier"] = sample["barrier"].merge("barrier" => "Delivered")
    Runner.validate_recovery_observations(sample, events)
    rejects(/terminal finalized again after delivery/) do
      Runner.validate_recovery_observations(sample, [finalized, *events])
    end
  end

  def test_warm_requires_the_distinct_timeout_and_successor_receipts
    serving = @cases.dig("Committed", "barrier").merge("barrier" => "Serving", "phase" => "B")
    timeout = serving.merge("barrier" => "LeaseTimedOut", "phase" => "2", "owner" => unique, "receipt" => unique)
    successor = serving.merge("barrier" => "SuccessorAdmitted", "phase" => "2/3", "receipt" => unique)
    sample = { "barrier" => serving, "timeout" => timeout, "successor" => successor }
    Runner.validate_warm_observations(sample, [serving, timeout, successor])
    incomplete = sample.merge("timeout" => serving, "successor" => serving)
    rejects(/incomplete warm ownership proof/) { Runner.validate_warm_observations(incomplete, [serving]) }
    [
      [{ "owner" => timeout["owner"] }, /wrong warm admission owner/],
      [{ "prior_undo" => serving["owner"] }, /wrong warm admission owner/],
      [{ "phase" => "2/2" }, /wrong warm admission generations/],
      [{ "phase" => "1/3" }, /wrong warm admission generations/]
    ].each do |changes, reason|
      changed = successor.merge(changes)
      rejects(reason, changes.inspect) do
        Runner.validate_warm_observations(sample.merge("successor" => changed), [serving, timeout, changed])
      end
    end
  end
end
