# frozen_string_literal: true

require "tmpdir"
require_relative "ios_replacement_crashes"

module RunIosApp
  extend self
  extend IosCommands
  BUNDLE = IosReplacementCrashes::BUNDLE
  PROJECT = "iosApp/Workeeper.xcodeproj"
  ROOT = Pathname("build/kmp-verification")
  APP = ROOT / "installed"
  PHOTO_FIXTURE = Pathname("iosApp/WorkeeperUITests/Fixtures/workeeper-picker.png")
  KOTLIN_DAEMON_CLASS = "org.jetbrains.kotlin.daemon.KotlinCompileDaemon"
  GRADLE_DAEMON_CLASS = "org.gradle.launcher.daemon.bootstrap.GradleDaemon"

  def owned_simulator_runtime(udid, inventory)
    inventory.fetch("devices").each do |runtime, devices|
      device = devices.find { |d| d["udid"] == udid }
      return { "simulator" => udid, "runtime" => runtime, "name" => device.fetch("name", "") } if device
    end
    raise ArgumentError, "owned simulator #{udid} missing from simctl inventory"
  end

  def is_java_daemon_command(line, klass)
    tokens = line.split
    index = tokens.index(klass)
    return false unless index
    parts = tokens.first(index).take_while { |token| !token.start_with?("-") }
    exe = parts.join(" ")
    exe == "java" || (exe.end_with?("/java") &&
      (parts.size == 1 || (exe.start_with?("/") && parts.drop(1).none? { |part| part.start_with?("/") })))
  end

  def is_kotlin_daemon_command(line)
    is_java_daemon_command(line, KOTLIN_DAEMON_CLASS)
  end

  def daemon_pids(klass)
    status, output = capture(["ps", "-axww", "-o", "pid=,uid=,stat=,args="], timeout: 10, merge_stderr: false)
    raise "cannot enumerate build daemons" unless status == 0
    output.lines.map do |line|
      pid, uid, state, args = line.split(" ", 4)
      next unless args && pid.match?(/\A\d+\z/) && uid.match?(/\A\d+\z/)
      next unless uid.to_i == Process.uid && pid.to_i > 1 && pid.to_i != Process.pid && !state.start_with?("Z")
      pid.to_i if is_java_daemon_command(args, klass)
    end.compact.sort
  end

  def kotlin_daemon_pids
    daemon_pids(KOTLIN_DAEMON_CLASS)
  end

  def gradle_daemon_pids
    daemon_pids(GRADLE_DAEMON_CLASS)
  end

  def signal_pids(pids, signal)
    pids.each do |pid|
      Process.kill(signal, pid)
      puts "Sent SIG#{signal} to Kotlin daemon PID #{pid}"
    rescue Errno::ESRCH
      next
    end
  end

  def wait_for_daemons(timeout, gradle: false)
    deadline = monotonic + timeout
    loop do
      kotlin = kotlin_daemon_pids
      others = gradle ? gradle_daemon_pids : []
      delay = deadline - monotonic
      return [kotlin, others] if (kotlin.empty? && others.empty?) || delay <= 0
      sleep([0.25, delay].min)
    end
  end

  def stop_build_daemons
    return unless ENV["GITHUB_ACTIONS"] == "true"
    code, output = capture(["./gradlew", "--stop"], timeout: 30)
    puts "./gradlew --stop #{code || 'timed out'} #{output.strip}"
    signal_pids(kotlin_daemon_pids, "TERM")
    kotlin, gradle = wait_for_daemons(15, gradle: true)
    unless kotlin.empty?
      signal_pids(kotlin, "KILL")
      wait_for_daemons(5)
    end
    unless gradle.empty?
      survivors = gradle_daemon_pids
      warn "Gradle daemon PIDs survived stop wait: #{survivors}" unless survivors.empty?
    end
  end

  def run(argv, log, expected = 0)
    args = argv.map(&:to_s)
    status = log.open("wx") do |io|
      pid = Process.spawn(*args, out: io, err: [:child, :out])
      Process.wait2(pid).last
    end
    code = status.exitstatus || -status.termsig
    puts "exit #{code}: #{args.join(' ')}"
    unless code == expected
      warn log.read.scrub.chars.last(12_000).join
      raise ArgumentError, "#{log}: expected exit #{expected}, observed #{code}"
    end
    code
  end

  def boot_device(udid)
    command("xcrun", "simctl", "boot", udid)
    command("xcrun", "simctl", "bootstatus", udid, "-b")
  end

  def device(label, runtime, boot: true)
    name = "Workeeper-app-#{ENV.fetch('GITHUB_RUN_ID', 'local')}-#{ENV.fetch('GITHUB_RUN_ATTEMPT', '1')}-#{label}"
    udid = command("xcrun", "simctl", "create", name, "com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro", runtime)
    begin
      boot_device(udid) if boot
      yield udid
    ensure
      begin
        capture(["xcrun", "simctl", "shutdown", udid], timeout: 60)
      ensure
        command("xcrun", "simctl", "delete", udid)
      end
    end
  end

  def views(bundle, directory)
    %w[summary tests].map do |view|
      path = directory / "#{view}.json"
      run(["xcrun", "xcresulttool", "get", "test-results", view, "--path", bundle], path)
      JSON.parse(path.read)
    end
  end

  def xcode(udid, derived)
    ["xcodebuild", "-project", PROJECT, "-scheme", "Workeeper", "-configuration", "Debug",
     "-destination", "platform=iOS Simulator,id=#{udid}", "-derivedDataPath", derived.to_s,
     "-parallel-testing-enabled", "NO"]
  end

  def exercise(runtime, build_root)
    evidence = APP / "positive"
    evidence.mkdir
    derived = build_root / "positive"
    device("positive", runtime, boot: false) do |udid|
      build = xcode(udid, derived)
      embed = evidence / "build.log"
      run([*build, "WORKKEEPER_CI_GRADLE=YES", "build-for-testing"], embed)
      stop_build_daemons
      count = IosAppResults.validate_embed(embed.read)
      boot_device(udid)
      observed_runtime = owned_simulator_runtime(udid, JSON.parse(command("xcrun", "simctl", "list", "-j")))
      raise "missing test photo fixture: #{PHOTO_FIXTURE}" unless PHOTO_FIXTURE.file?
      command("xcrun", "simctl", "addmedia", udid, PHOTO_FIXTURE.to_s)
      bundle = evidence / "Workeeper.xcresult"
      code = run([*build, "-resultBundlePath", bundle.expand_path.to_s, "test-without-building"], evidence / "test.log")
      summary, tests = views(bundle, evidence)
      ids = IosAppResults.validate(summary, tests, udid)
      (evidence / "run.json").write(JSON.pretty_generate(device: observed_runtime, identities: ids, exit: code,
                                                         summary: count, bundle_id: BUNDLE, scheme: "Workeeper"))
      recovery(udid, evidence, derived)
    end
    FileUtils.remove_entry_secure(derived.to_s)
  end

  def app_database(udid)
    data = Pathname(command("xcrun", "simctl", "get_app_container", udid, BUNDLE, "data")).realpath
    raise "unowned app container" unless [udid, "Application"].all? { |part| data.each_filename.include?(part) }
    path = data / "Library/Application Support/Workeeper/app.db"
    raise "installed app database missing" unless path.file? && !path.symlink? && path.realpath == path
    path
  end

  def recovery(udid, evidence, derived)
    running = lambda do
      command("xcrun", "simctl", "spawn", udid, "launchctl", "list").lines.any? do |line|
        parts = line.split
        parts.any? && parts.first.match?(/\A\d+\z/) && parts.last.include?("#{BUNDLE}[")
      end
    end
    command("xcrun", "simctl", "terminate", udid, BUNDLE) if running.call
    raise "installed app is still using its database" if running.call
    sentinel = uuid
    command("sqlite3", "-bail", app_database(udid),
            "BEGIN; CREATE TABLE phase8_sentinel (value TEXT PRIMARY KEY); " \
            "INSERT INTO phase8_sentinel VALUES ('#{sentinel}'); PRAGMA user_version = 87008; COMMIT;")
    original = IosTestPlan.only((derived / "Build/Products").glob("*.xctestrun"))
    control = IosTestPlan.configure(original, "unsupported-version", "EXPECTED_RECOVERY" => "YES")
    folder = evidence / "recovery"
    folder.mkdir
    bundle = folder / "Recovery.xcresult"
    identity = IosAppResults::RECOVERY
    run(["xcodebuild", "-xctestrun", control, "-destination", "platform=iOS Simulator,id=#{udid}",
         "-parallel-testing-enabled", "NO", "-resultBundlePath", bundle.expand_path,
         "-only-testing:#{identity}", "test-without-building"], evidence / "recovery.log")
    summary, tests = views(bundle, folder)
    observed = IosAppResults.validate(summary, tests, udid, [identity])
    raise "recovery proof missing" unless observed == { identity => "Passed" }
    path = app_database(udid)
    raise "unsupported database version changed" unless command("sqlite3", "-readonly", path, "PRAGMA user_version") == "87008"
    values = command("sqlite3", "-readonly", "-json", path, "SELECT value FROM phase8_sentinel")
    raise "sentinel changed" unless JSON.parse(values) == [{ "value" => sentinel }]
    (evidence / "sentinel.json").write(JSON.generate(version: 87008, sentinel: sentinel, device: udid))
  end

  def exercise_replacements(runtime, build_root, evidence, tree)
    evidence.mkdir
    nonce = uuid
    derived = build_root / "replacement"
    device("replacement-build", runtime, boot: false) do |udid|
      run([*xcode(udid, derived), "SWIFT_ACTIVE_COMPILATION_CONDITIONS=$(inherited) WORKKEEPER_REPLACEMENT_FIXTURE",
           "WORKKEEPER_REPLACEMENT_FIXTURE=YES", "WORKKEEPER_CI_GRADLE=YES", "build-for-testing"], evidence / "build.log")
    end
    stop_build_daemons
    summary = IosAppResults.validate_embed((evidence / "build.log").read)
    products = derived / "Build/Products"
    plan = IosTestPlan.only(products.glob("*.xctestrun"))
    app = products / "Debug-iphonesimulator/Workeeper.app"
    cases = {}
    points = IosReplacementCrashes::POINTS.keys
    ["Warm", *points].each do |point|
      folder = evidence / point
      folder.mkdir
      device("replacement-#{point}", runtime) do |udid|
        cases[point] = IosReplacementCrashes.trial(udid, app, plan, folder, nonce, tree, point, method(:views))
        (folder / "case.json").write(JSON.pretty_generate(cases[point]))
        puts "Installed #{point} passed on #{udid}"
      end
    end
    raise "missing Warm case" unless (%w[barrier timeout successor live_rows] - cases.fetch("Warm").keys).empty?
    IosReplacementCrashes.validate_crash_cases(cases.slice(*points), tree, BUNDLE, nonce)
    (evidence / "run.json").write(JSON.pretty_generate(nonce: nonce, source_tree: tree, build: summary, cases: cases))
  end

  def main
    APP.mkpath
    available = JSON.parse(command("xcrun", "simctl", "list", "runtimes", "-j")).fetch("runtimes")
    runtime = available.select { |r| r["isAvailable"] && r.fetch("identifier").include?(".iOS-") }
                       .max_by { |r| r.fetch("version").split(".").map(&:to_i) }.fetch("identifier")
    tree = command("git", "rev-parse", "HEAD^{tree}")
    Dir.mktmpdir("workeeper-app-", ENV.fetch("RUNNER_TEMP")) do |tmp|
      root = Pathname(tmp).realpath
      run(["xcodebuild", "-list", "-project", PROJECT], APP / "project.log")
      exercise(runtime, root)
      exercise_replacements(runtime, root, APP / "replacement", tree)
    end
  end
end

if $PROGRAM_NAME == __FILE__
  $stdout.sync = true
  RunIosApp.main
end
