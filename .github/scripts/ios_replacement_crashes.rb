# frozen_string_literal: true

require "fileutils"
require "uri"
require_relative "ios_replacement_destination"
require_relative "ios_replacement_evidence"
require_relative "ios_test_plan"

module IosReplacementCrashes
  extend self

  class XcodeProcess
    def initialize(argv, log)
      @pid = Process.spawn(*argv, out: log, err: [:child, :out])
      @wait = Process.detach(@pid)
    end

    def poll
      return if @wait.alive?
      status = @wait.value
      status.exitstatus || -status.termsig
    end

    def wait(seconds)
      raise Timeout::Error, "timed out" unless @wait.join(seconds)
      poll
    end

    def send_signal(signal)
      Process.kill(signal, @pid)
    end
  end

  def start_xcodebuild(args, log)
    XcodeProcess.new(args, log)
  end

  def wait_for_destination(*args)
    IosReplacementDestination.wait_for_destination(*args)
  end

  def sim(*args)
    command("xcrun", "simctl", *args)
  end

  def row_sets(database, nonce)
    check(database.file? && !database.symlink?, "missing owned database #{database.basename}")
    query = "SELECT t.name AS training, e.name AS exercise FROM training_table AS t " \
            "JOIN training_exercise_table AS r ON r.training_uuid=t.uuid JOIN exercise_table AS e ON e.uuid=r.exercise_uuid"
    path = URI::DEFAULT_PARSER.escape(database.expand_path.to_s, /[^a-zA-Z0-9._~\/-]/)
    rows = command("sqlite3", "-readonly", "-json", "file:#{path}?mode=ro&immutable=1", query)
    return [] if rows.empty?
    JSON.parse(rows).map { |r| r.fetch_values("training", "exercise") }
        .select { |pair| pair.any? { |s| s.end_with?(nonce) } }.sort
  end

  def running(udid)
    sim("spawn", udid, "launchctl", "list").lines.map do |line|
      fields = line.split
      fields[0].to_i if fields.size == 3 && fields[0].match?(/\A\d+\z/) && fields[2].include?("#{BUNDLE}[")
    end.compact
  end

  def read_event(path)
    return unless path.exist?
    check(path.file? && !path.symlink?, "unsafe receipt file")
    JSON.parse(path.read)
  end

  def journal_transactions(udid)
    predicate = %Q(process == "installd" AND category == "TransactionLog" AND eventMessage BEGINSWITH "#{BUNDLE}/")
    sim("spawn", udid, "log", "show", "--style", "compact", "--info", "--last", "1h", "--predicate", predicate)
      .lines(chomp: true).select { |line| line.include?("TransactionLog] #{BUNDLE}/") }
  end

  def deployment(udid)
    data, app = %w[data app].map { |kind| Pathname(sim("get_app_container", udid, BUNDLE, kind)).realpath }
    check([data, app].all? { |p| p.each_filename.include?(udid) }, "installation outside the owned simulator")
    executable = IosTestPlan.executable(app, BUNDLE)
    { "container" => data.to_s, "executable" => executable.to_s, "executable_inode" => executable.stat.ino,
      "container_inode" => data.stat.ino, "bundle_inode" => app.stat.ino }
  end

  def inspect_barrier(point, before, data, nonce)
    owners = before.fetch_values("owner", "prior_undo")
    check_ids(owners, "undo identities")
    check(owners.all? { |s| s.downcase == s }, "invalid undo identities")
    support = data / "Library/Application Support"
    live = row_sets(support / "Workeeper/app.db", nonce)
    check(live == expected(point == "Prepared" ? ["A", "Late A"] : ["B"], nonce), "wrong live training/exercise rows before SIGKILL")
    owners.take(point == "Warm" ? 1 : 2).each_with_index do |owner, index|
      db = support / "WorkeeperInstallation/undo_#{owner}.db"
      check(row_sets(db, nonce) == expected(index.zero? ? ["A", "Late A"] : ["P"], nonce), "wrong immutable undo rows")
    end
    live
  end

  def wait_for(process, deadline, reason)
    while monotonic < deadline
      check(process.poll.nil?, "XCTest exited before #{reason}")
      result = yield
      return result if result
      sleep(0.2)
    end
    raise reason
  end

  def ready(directory, stage, token)
    marker = directory / "#{stage}.ready"
    return false unless marker.file?
    check(!marker.symlink? && marker.read == token, "wrong test runner checkpoint")
    true
  end

  def runner(process, udid, point, token, started)
    last = nil
    wait_for(process, started + STARTUP_SECONDS, "XCTest runner startup") do
      code, lookup = capture(["xcrun", "simctl", "get_app_container", udid, RUNNER, "data"], timeout: 5, merge_stderr: false)
      next unless code == 0
      data = Pathname(lookup.strip).realpath
      check(data.each_filename.include?(udid), "test runner on another simulator")
      if data != last
        puts "#{point} observed XCTRunner data container #{data.basename} on #{udid}"
        last = data
      end
      directory = data / "Library/Caches/PhaseNine-#{token}"
      next unless ready(directory, "runner-started", token)
      puts "#{point} accepted XCTRunner data container #{data.basename} on #{udid}"
      directory
    rescue Errno::ENOENT
      nil
    end
  end

  def write_json(path, value)
    path.write(JSON.pretty_generate(value))
  end

  def coordinate(process, folder, udid, nonce, token, source, point, built, started)
    handshake = runner(process, udid, point, token, started)
    entry = monotonic
    puts format("%s XCTest started after %.1fs", point, entry - started)
    wait_for(process, entry + 180, "fixture deployment readiness") { ready(handshake, "deployed", token) }
    puts format("%s fixture ready %.1fs after XCTest entry", point, monotonic - entry)
    baseline = deployment(udid)
    data = Pathname(baseline.fetch("container"))
    receipts = data / "Library/Caches/PhaseNine"
    executable = Pathname(baseline.fetch("executable"))
    check(digest(executable) == digest(built), "XCTest deployed a different executable")
    built.dirname.glob("*.debug.dylib").each do |lib|
      check(digest(executable.dirname / lib.basename) == digest(lib), "XCTest deployed a different app library")
    end
    tx = journal_transactions(udid)
    check(tx.any? { |row| row.include?("Success (End) : Install (New)") }, "missing initial target deployment")
    (folder / "install-before.log").write(tx.join("\n") + "\n")
    identity = { "udid" => udid, "bundle" => BUNDLE, "nonce" => nonce, "case_nonce" => token, "source_tree" => source }
    observations, relaunches, admissions = {}, {}, []
    observe = lambda do |stage|
      actual = observations[stage] = deployment(udid)
      write_json(folder / "deployment.json", identity.merge(point: point, baseline: baseline,
                                                            observations: observations, relaunches: relaunches))
      check(actual["container"] == baseline["container"], "data-container path mismatch")
      check(actual == baseline, "installed target identity changed")
    end
    validate = lambda do |event|
      check(event && identity.all? { |key, value| event[key] == value }, "fixture identity mismatch")
      check(event["container"] == baseline["container"], "fixture data-container path mismatch")
      event
    end
    release = lambda do |stage|
      check(ready(handshake, stage, token), "missing test runner checkpoint")
      (handshake / "#{stage}.continue").write(token)
    end
    observe.call("baseline")
    initial = validate.call(read_event(IosTestPlan.only(receipts.glob("*-Launch.json"))))
    pid = initial["pid"]
    check(initial["phase"] == "Fixture" && running(udid) == [pid], "wrong initial fixture process")
    (receipts / "start-#{token}").write(initial.fetch("launch"))
    barrier = wait_for(process, monotonic + 150, "the durable barrier") do
      error = read_event(receipts / "Error.json")
      check(!error, "fixture failed: #{error}")
      check(running(udid) == [pid], "fixture exited before durable barrier")
      read_event(receipts / "#{point == 'Warm' ? 'Serving' : point}.json")
    end
    before = validate.call(barrier)
    check(before.values_at("pid", "launch") == [pid, initial["launch"]], "barrier belongs to another launch")
    observe.call("barrier")
    live = inspect_barrier(point, before, data, nonce)
    write_json(folder / "barrier.json", barrier: before, live_rows: live)
    if point == "Warm"
      release.call("deployed")
    else
      path = command("ps", "-p", pid, "-o", "comm=")
      check(pid.is_a?(Integer) && pid > 1 && Pathname(path).realpath == executable && running(udid) == [pid], "unowned barrier PID")
      Process.kill("KILL", pid)
      wait_for(process, monotonic + 20, "external SIGKILL exit") { running(udid).empty? }
      observe.call("exit")
      write_json(folder / "kill.json", signal: 9, pid: pid, launch: initial["launch"], executable: path, remaining_pids: [])
      CHECKPOINTS.each_key.with_index(1) do |stage, index|
        wait_for(process, monotonic + 140, stage) { ready(handshake, stage, token) }
        check(running(udid).empty?, "ordinary relaunch requires the prior process to exit")
        label, _, new_pid = sim("launch", udid, BUNDLE).rpartition(": ")
        check(label == BUNDLE && new_pid.match?(/\A\d+\z/) && new_pid.to_i != pid, "unexpected ordinary launch")
        file, event = wait_for(process, monotonic + 60, "ordinary admission") do
          found = receipts.glob("*-Admitted.json").find do |receipt|
            validate.call(read_event(receipt))["pid"] == new_pid.to_i
          end
          next [found, validate.call(read_event(found))] if found
          errors = receipts.glob("*-Error.json").map { |receipt| read_event(receipt) }
          check(errors.empty?, "fixture admission failed: #{errors}")
          nil
        end
        check(running(udid) == [event["pid"]], "admitted process already exited")
        admissions << event
        relaunches[stage] = { pid: new_pid.to_i, launch: event["launch"], admission_sha256: digest(file) }
        observe.call("relaunch-#{index}")
        release.call(stage)
      end
    end
    code = process.wait(180)
    check(code == 0, "installed XCTest exited #{code}")
    observe.call("completion")
    after = journal_transactions(udid)
    (folder / "install-after.log").write(after.join("\n") + "\n")
    check(tx == after, "target installation transaction during measured case")
    [data, before, live, admissions]
  end

  def trial(udid, binary, plan, directory, nonce, source, point, views)
    token = uuid
    dataset = %w[Prepared Renamed].include?(point) ? "A" : "B"
    identity = point == "Warm" ? WARM_TEST : TEST
    specific = IosTestPlan.configure(plan, "#{point}-#{nonce}",
                                     "EXPECTED_DATASET" => dataset, "PHASE_NINE_NONCE" => nonce,
                                     "PHASE_NINE_SOURCE" => source, "PHASE_NINE_CASE" => token, "PHASE_NINE_POINT" => point)
    result = directory / "Recovery.xcresult"
    args = ["xcodebuild", "-xctestrun", specific.to_s, "-destination", "platform=iOS Simulator,id=#{udid}",
            "-destination-timeout", STARTUP_SECONDS.to_s, "-parallel-testing-enabled", "NO",
            "-only-testing:#{identity}", "-resultBundlePath", result.expand_path.to_s]
    args.concat(["-collect-test-diagnostics", "never"]) unless point == "Warm"
    args << "test-without-building"
    executable = IosTestPlan.executable(binary, BUNDLE)
    write_json(directory / "command.json", args)
    FileUtils.cp(specific, directory / "case.xctestrun")
    wait_for_destination(udid, specific, directory, monotonic + STARTUP_SECONDS)
    started = monotonic
    data, before, live, admissions = (directory / "test.log").open("wx") do |log|
      process = start_xcodebuild(args, log)
      begin
        coordinate(process, directory, udid, nonce, token, source, point, executable, started)
      ensure
        { "INT" => 60, "KILL" => 10 }.each do |signal, limit|
          break unless process.poll.nil?
          begin
            process.send_signal(signal)
            process.wait(limit)
          rescue SystemCallError, Timeout::Error => e
            log.puts "xcodebuild cleanup after SIG#{signal}: #{e.message}"
            log.flush
          end
        end
        write_json(directory / "xcode-exit.json", process.poll)
      end
    end
    summary, hierarchy = views.call(result, directory)
    observed = IosAppResults.validate(summary, hierarchy, udid, [identity])
    check(observed.keys == [identity], "unrelated installed recovery test")
    receipts = directory / "observations"
    FileUtils.cp_r(data / "Library/Caches/PhaseNine", receipts, dereference_root: false)
    events = receipts.glob("*.json").reject { |p| p.basename.to_s == "installation.json" }.map { |p| read_event(p) }
    launches = validate_launches(point, before["launch"], events)
    sample = read_event(directory / "barrier.json")
    check(sample.is_a?(Hash), "missing barrier sample")
    if point == "Warm"
      serving = read_event(receipts / "Serving.json")
      check(serving && serving["source_tree"] == source, "missing warm terminal")
      live = row_sets(data / "Library/Application Support/Workeeper/app.db", nonce)
      check(live == expected(["B"], nonce), "warm swap did not install B")
      launch = launches.values.first
      timeout = read_event(receipts / "LeaseTimedOut.json")
      successor = read_event(receipts / "SuccessorAdmitted.json")
      record = { "barrier" => serving, "timeout" => timeout, "successor" => successor, "live_rows" => live }
      validate_barrier_sample(point, record, sample, nonce)
      process = serving.values_at("pid", "launch")
      check(launch.values_at("pid", "launch") == process, "warm proof crossed a process boundary")
      check([timeout, successor].all? { |e| e && e.values_at("pid", "launch") == process }, "warm swap lacks admission evidence")
      validate_warm_observations(record, events)
      return record
    end
    check(read_event(receipts / "#{point}.json") == before, "barrier differs from raw fixture receipt")
    first = read_event(IosTestPlan.only(receipts.glob("*-Delivered.json")))
    check(admissions.size == CHECKPOINTS.size && receipts.glob("*-Admitted.json").size == CHECKPOINTS.size,
          "XCTest did not prove all normal admissions")
    recovered, unacknowledged, intermediate, post_write = admissions
    check(first.values_at("launch", "pid") == recovered.values_at("launch", "pid"), "delivery and admission belong to different launches")
    check([recovered, post_write].all? { |e| e["prior_undo"] == first["prior_undo"] }, "active pointer changed across normal relaunch")
    support = data / "Library/Application Support"
    active = dataset == "A" ? ["P"] : ["A", "Late A"]
    check_ids([first["prior_undo"]], "active undo")
    undo = support / "WorkeeperInstallation/undo_#{first['prior_undo']}.db"
    check(row_sets(undo, nonce) == expected(active, nonce), "active undo contains a different dataset")
    record = {
      "barrier" => before, "relaunch" => first, "post_write" => post_write, "unacknowledged_launch" => unacknowledged,
      "intermediate_launch" => intermediate, "signal" => 9, "exit_observed" => true, "live_rows_before_kill" => live,
      "observed_pre_kill" => point == "Prepared" ? "A" : "B", "observed_recovery" => dataset,
      "active_undo" => first["prior_undo"], "terminal" => first["phase"], "terminal_owner" => first["owner"],
      "late_write_present" => dataset == "A", "post_write_survived" => true
    }
    validate_barrier_sample(point, record, sample, nonce)
    validate_recovery_observations(record, events)
    measured = read_event(directory / "deployment.json")
    check(measured.is_a?(Hash), "missing measured deployment")
    check(measured.values_at("point", "case_nonce", "nonce", "source_tree", "bundle", "udid") ==
          [point, token, nonce, source, BUNDLE, udid], "wrong measured deployment")
    validate_relaunch_checkpoints(record, receipts, measured["relaunches"])
    admissions.each do |event|
      check(launches.dig(event["launch"], "pid") == event["pid"], "admission differs from launch")
    end
    record
  end
end
