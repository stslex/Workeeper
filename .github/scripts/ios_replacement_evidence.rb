# frozen_string_literal: true

require_relative "ios_app_results"

module IosReplacementCrashes
  extend self
  extend IosCommands
  TEST = "WorkeeperUITests/ReplacementRowsTests/testNormalLaunchRecoversExactTrainingAndExercise"
  WARM_TEST = "WorkeeperUITests/ReplacementRowsTests/testWarmSwapShowsOnlyIncomingRows"
  BUNDLE = "io.github.stslex.workeeper.dev"
  RUNNER = "#{BUNDLE}.WorkeeperUITests.xctrunner"
  STARTUP_SECONDS = 360
  POINTS = {
    "Prepared" => %w[Prepared A A], "Renamed" => %w[Prepared B A],
    "Committed" => %w[Committed B B], "Delivered" => %w[Finalized B B]
  }.freeze
  CHECKPOINTS = { "deployed" => "relaunch", "before-acknowledgement" => "unacknowledged_launch",
                  "post-acknowledgement" => "intermediate_launch", "post-write" => "post_write" }.freeze

  def check(condition, message)
    raise ArgumentError, message unless condition
  end

  def check_ids(values, label)
    check(values.uniq.size == values.size, "duplicate #{label}")
    values.each do |value|
      check(value.is_a?(String) && value.match?(/\A[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\z/i), "invalid #{label}")
    end
  end

  def expected(labels, nonce)
    labels.map { |label| ["#{label} training #{nonce}", "#{label} exercise #{nonce}"] }.sort
  end

  def validate_crash_cases(cases, source, bundle, nonce)
    check(cases.keys.sort == POINTS.keys.sort, "missing durable crash case")
    receipts, launches, pids, devices = [], [], [], []
    POINTS.each do |point, (phase, installed, recovered)|
      record = cases.fetch(point)
      before = record.fetch("barrier")
      check(before.values_at("barrier", "phase") == [point, phase], "wrong durable barrier")
      check(record.values_at("observed_pre_kill", "observed_recovery") == [installed, recovered], "dataset differs from durable phase")
      check_ids(before.values_at("owner", "prior_undo"), "restore owner")
      check(record["active_undo"] == before[recovered == "B" ? "owner" : "prior_undo"], "wrong undo owner after process loss")
      check(record["terminal"] == (recovered == "B" ? "RestoreSucceeded" : "RestoreFailed"), "wrong terminal origin")
      check(record["signal"] == 9 && record["exit_observed"] == true, "missing process exit")
      check(record["post_write_survived"] == true, "missing durable post-recovery write")
      check(record["late_write_present"] == (recovered == "A"), "late-write sentinel mismatch")
      [before, *record.fetch_values(*CHECKPOINTS.values)].each do |event|
        check(event.values_at("source_tree", "nonce") == [source, nonce], "wrong crash source or nonce")
        check(event.values_at("bundle", "udid") == [bundle, before["udid"]], "installation changed during recovery")
        check(event["container"] == before["container"], "data-container path mismatch")
        check(event.fetch("container").split("/").include?(before["udid"]), "container belongs to another device")
        check(event["pid"].is_a?(Integer) && event["pid"] > 1, "missing app PID")
        receipts << event["receipt"]
        launches << event["launch"]
        pids << event["pid"]
      end
      devices << before["udid"]
    end
    check_ids(receipts, "receipt")
    check_ids(launches, "launch")
    check_ids(devices, "case device")
    check(pids.uniq.size == pids.size, "reused crash process")
  end

  def validate_barrier_sample(point, record, sample, nonce)
    before, measured = record.fetch("barrier"), sample.fetch("barrier")
    check_ids(before.values_at("owner", "prior_undo"), "restore owner")
    if point == "Warm"
      [before, measured].each { |event| check_ids([event["receipt"]], "warm barrier receipt") }
      check(measured == before.merge("receipt" => measured["receipt"]), "barrier receipt differs")
      check(measured.values_at("barrier", "phase") == %w[Serving B], "wrong warm serving barrier")
    else
      check(measured == before, "barrier receipt differs")
    end
    rows = expected(point == "Prepared" ? ["A", "Late A"] : ["B"], nonce)
    summary = record[point == "Warm" ? "live_rows" : "live_rows_before_kill"]
    check(sample["live_rows"] == summary && summary == rows, "barrier SQL rows differ")
  end

  def validate_launches(point, initial, events)
    observed = events.select { |e| e["barrier"] == "Launch" }
    launches = observed.to_h { |e| [e["launch"], e] }
    check(launches.size == observed.size && launches.size == (point == "Warm" ? 1 : 1 + CHECKPOINTS.size) &&
          launches.key?(initial), "missing independent launches")
    launches.each do |launch, event|
      phase = launch == initial ? "Fixture" : "Normal"
      check(event.values_at("phase", "owner", "prior_undo") == [phase, "", ""], "wrong launch role")
    end
    launches
  end

  def validate_warm_observations(record, events)
    serving, timeout, successor = record.values_at("barrier", "timeout", "successor")
    check(events.select { |e| e["barrier"] == "LeaseTimedOut" } == [timeout] &&
          events.select { |e| e["barrier"] == "SuccessorAdmitted" } == [successor], "incomplete warm ownership proof")
    check_ids([serving["owner"], serving["prior_undo"], timeout["owner"]], "warm restore owner")
    check([timeout, successor].all? { |e| e["prior_undo"] == serving["prior_undo"] } &&
          successor["owner"] == serving["owner"], "wrong warm admission owner")
    ids = successor["phase"].match(/\A([1-9]\d*)\/([1-9]\d*)\z/)
    check(ids && ids[1] == timeout["phase"] && ids[1] != ids[2], "wrong warm admission generations")
  end

  def validate_recovery_observations(record, events)
    before, delivered = record.fetch_values("barrier", "relaunch")
    check(events.select { |e| e["barrier"] == "Delivered" && e != before } == [delivered], "missing raw terminal delivery")
    check(delivered.values_at("phase", "owner", "prior_undo") == record.values_at("terminal", "terminal_owner", "active_undo"),
          "terminal differs from raw delivery")
    if record["terminal"] == "RestoreFailed"
      check_ids([delivered["owner"]], "compensation owner")
      check(!before.values_at("owner", "prior_undo").include?(delivered["owner"]), "compensation reused restore owner")
    else
      check(delivered["owner"] == before["owner"], "committed terminal has another owner")
    end
    admissions = events.select { |e| e["barrier"] == "Admitted" }
    successors = record.fetch_values(*CHECKPOINTS.values.drop(1))
    ids = [delivered, *successors].map { |entry| entry["launch"] }
    check(ids.uniq.size == CHECKPOINTS.size && !ids.include?(before["launch"]) &&
          admissions.map { |e| e["launch"] }.sort == ids.sort && (successors - admissions).empty?, "missing raw recovery launch")
    check(admissions.all? { |e| e["prior_undo"] == record["active_undo"] }, "active undo differs from raw admission")
    finalized = events.select { |e| e["barrier"] == "Finalized" }
    if before["barrier"] == "Delivered"
      check(finalized.empty?, "terminal finalized again after delivery")
    else
      check(finalized.size == 1 && finalized.first == delivered.merge("barrier" => "Finalized", "receipt" => finalized.first["receipt"]),
            "finalization differs from raw delivery")
    end
  end

  def validate_relaunch_checkpoints(record, raw, relaunches)
    check(relaunches.is_a?(Hash) && relaunches.keys.sort == CHECKPOINTS.keys.sort, "missing ordered relaunch checkpoints")
    CHECKPOINTS.each do |stage, role|
      event, observed = record.fetch(role), relaunches.fetch(stage)
      check(event.values_at("launch", "pid") == observed.values_at("launch", "pid"), "recovery launch differs at #{stage}")
      check_ids([event.fetch("launch")], "recovery launch")
      path = raw / "#{event['launch']}-Admitted.json"
      check(path.file? && !path.symlink? && digest(path) == observed["admission_sha256"], "raw admission differs at #{stage}")
      admission = JSON.parse(path.read)
      check(admission.values_at("barrier", "pid", "launch") == ["Admitted", observed["pid"], observed["launch"]],
            "raw admission differs at #{stage}")
    end
  end
end
