# frozen_string_literal: true

require_relative "ios_test_support"
require "ios_app_results"
require "run_ios_app"

class InstalledAppEvidenceTest < IosEvidenceTest
  Results = IosAppResults
  App = RunIosApp

  def setup
    @udid = "8ba0d52c-d4da-4d5e-9ddd-48a2edd61574"
    @summary, @nodes = evidence(@udid, Results::REQUIRED)
  end

  def test_both_named_identities_must_pass_on_the_owned_device
    actual = Results.validate(@summary, @nodes, @udid)
    assert_equal Results::REQUIRED.sort, actual.keys.sort
    rejects(/wrong app simulator/) { Results.validate(@summary, @nodes, "another-simulator") }
    { "skippedTests" => 1, "expectedFailures" => 1, "totalTestCount" => 0 }.each do |key, value|
      rejects(nil, key) { Results.validate(@summary.merge(key => value), @nodes, @udid) }
    end
    [Results::HOST, Results::PERSISTENCE].each do |identity|
      nodes = JSON.parse(JSON.generate(@nodes))
      target = nodes.fetch("testNodes").find { |node| node.fetch("nodeIdentifierURL").end_with?(identity) }
      target["nodeIdentifierURL"] += "Renamed"
      rejects(/installed suite did not pass all identities/, identity) { Results.validate(@summary, nodes, @udid) }
    end
  end

  def test_static_embed_requires_ci_flags_tasks_and_build_successful
    log = <<~LOG
      Workeeper Gradle :app:ios:embedAndSignAppleFrameworkForXcode -PciVerification=true --build-cache --console=plain
      > Task :app:ios:linkDebugFrameworkIosSimulatorArm64 FROM-CACHE
      > Task :app:ios:assembleDebugAppleFrameworkForXcodeIosSimulatorArm64
      > Task :app:ios:syncComposeResourcesForIos UP-TO-DATE
      > Task :app:ios:embedAndSignAppleFrameworkForXcode SKIPPED
      BUILD SUCCESSFUL in 4s
      300 actionable tasks: 10 executed, 290 from cache
    LOG
    assert_equal "300 actionable tasks: 10 executed, 290 from cache", Results.validate_embed(log)
    ["--build-cache", "> Task :app:ios:syncComposeResourcesForIos UP-TO-DATE\n", "BUILD SUCCESSFUL in 4s\n"].each do |part|
      rejects(nil, part) { Results.validate_embed(log.sub(part, "")) }
    end
  end

  def test_is_kotlin_daemon_command_filters_java_kotlin_daemons_only
    klass = App::KOTLIN_DAEMON_CLASS
    [
      "/usr/bin/java -Xmx2g #{klass}",
      "java -cp /a/b #{klass} -autoshutdownIdleSeconds=7200",
      "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java -Xmx2g #{klass}"
    ].each { |line| assert App.is_kotlin_daemon_command(line), line }
    [
      "/usr/bin/java -Xmx3584m org.gradle.launcher.daemon.bootstrap.GradleDaemon 9.3.1",
      "/usr/bin/java -Xmx1g worker.org.gradle.process.internal.worker.GradleWorkerMain",
      "grep #{klass}", "bash /tmp/helper /usr/bin/java #{klass}", "ruby -e puts #{klass}"
    ].each { |line| refute App.is_kotlin_daemon_command(line), line }
  end

  def test_kotlin_daemon_pids_filters_uid_self_zombies_and_unrelated_processes
    klass = App::KOTLIN_DAEMON_CLASS
    gradle = App::GRADLE_DAEMON_CLASS
    ps = <<~PS
        202 501 S    /usr/bin/java -Xmx2g #{klass}
        101 501 S    /Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java -Xmx2g #{klass}
        303 502 S    /usr/bin/java -Xmx2g #{klass}
        404 501 Z+   /usr/bin/java -Xmx2g #{klass}
        999 501 S    /usr/bin/java -Xmx2g #{klass}
        505 501 S    /usr/bin/java -Xmx3584m #{gradle}
        506 502 S    /usr/bin/java -Xmx3584m #{gradle}
        507 501 Z    /usr/bin/java -Xmx3584m #{gradle}
        606 501 S    grep #{klass}
    PS
    capture = lambda do |args, timeout:, **_options|
      assert_equal ["ps", "-axww", "-o", "pid=,uid=,stat=,args="], args
      assert_equal 10, timeout
      [0, ps]
    end
    substitute(Process, uid: -> { 501 }, pid: -> { 999 }) do
      substitute(App, capture: capture) do
        assert_equal [101, 202], App.kotlin_daemon_pids
        assert_equal [505], App.gradle_daemon_pids
      end
    end
  end

  def stop_daemons(kotlin: -> { [] }, gradle: -> { [] }, reply: [0, ""])
    @kills, @sleeps, stops = [], [], []
    now = 0.0
    capture = lambda do |args, timeout:, **_options|
      stops << [args, timeout]
      reply
    end
    kill = lambda do |signal, pid|
      @kills << [pid, signal_number(signal), now]
      1
    end
    advance = lambda do |seconds|
      @sleeps << seconds
      now += seconds
      flunk "daemon waits exceeded their budget" if now > 21 || @sleeps.size > 200
    end
    capture_io do
      substitute(Process, kill: kill) do
        substitute(App, capture: capture, kotlin_daemon_pids: kotlin, gradle_daemon_pids: gradle,
                        monotonic: -> { now }, sleep: advance) do
          with_env("GITHUB_ACTIONS" => "true") { App.stop_build_daemons }
        end
      end
    end
    assert_equal [[["./gradlew", "--stop"], 30]], stops
  end

  def test_stop_build_daemons_runs_gradle_stop_and_terminates_cleanly_without_sigkill
    replies = [[101, 202], []]
    stop_daemons(kotlin: -> { replies.shift || flunk("unexpected additional Kotlin poll") })
    assert_equal [[101, Signal.list["TERM"], 0], [202, Signal.list["TERM"], 0]], @kills
    assert_empty replies
  end

  def test_stop_build_daemons_waits_for_gradle_daemon_drain_without_signaling_it
    replies = [[777], [777], []]
    stop_daemons(gradle: -> { replies.shift || flunk("unexpected additional Gradle poll") },
                 reply: [0, "1 Daemon stopped\n"])
    assert_empty @kills
    assert_empty replies
    assert_equal 2, @sleeps.size
  end

  def test_stop_build_daemons_noop_when_no_kotlin_daemons_and_tolerates_gradle_timeout
    stop_daemons(reply: [nil, ""])
    assert_empty @kills
  end

  def test_stop_build_daemons_escalates_to_sigkill_only_after_15s_timeout
    kotlin = -> { @kills.any? { |_, signal, _| signal == Signal.list["KILL"] } ? [] : [303] }
    stop_daemons(kotlin: kotlin)
    assert_equal [[303, Signal.list["TERM"], 0], [303, Signal.list["KILL"], 15]], @kills
  end

  def test_device_context_defers_boot_when_requested_and_always_cleans_up
    with_env("GITHUB_RUN_ID" => "123", "GITHUB_RUN_ATTEMPT" => "2") do
      [false, true].each do |boot|
        commands = []
        command = lambda do |*args|
          commands << args
          args.take(3) == %w[xcrun simctl create] ? "UDID-1" : ""
        end
        shutdown = lambda do |args, **_options|
          commands << args
          [0, ""]
        end
        substitute(App, command: command, capture: shutdown) do
          error = assert_raises(RuntimeError) do
            App.device("positive", "runtime", boot: boot) do |udid|
              assert_equal "UDID-1", udid
              raise "boom"
            end
          end
          assert_equal "boom", error.message
        end
        expected = [[
          "xcrun", "simctl", "create", "Workeeper-app-123-2-positive",
          "com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro", "runtime"
        ]]
        if boot
          expected << %w[xcrun simctl boot UDID-1]
          expected << %w[xcrun simctl bootstatus UDID-1 -b]
        end
        expected << %w[xcrun simctl shutdown UDID-1]
        expected << %w[xcrun simctl delete UDID-1]
        assert_equal expected, commands
      end
    end
  end

  def test_exercise_builds_shutdown_stops_daemons_then_boots_and_tests
    root = scratch
    app, build, photo = root / "installed", root / "derived", root / "workeeper-picker.png"
    app.mkdir
    build.mkdir
    photo.binwrite("png")
    events = []
    device = lambda do |label, _runtime, boot: true, &block|
      events << [:device, label, boot]
      block.call("udid-#{label}")
    end
    run = lambda do |args, log, expected = 0|
      events << [:run, args.last, expected]
      log.write("ok")
      (build / "positive").mkpath if args.last == "build-for-testing"
      expected
    end
    command = lambda do |*args|
      events << [:command, args.take(3)]
      args.take(3) == %w[xcrun simctl list] ? JSON.generate("devices" => {}, "runtimes" => []) : ""
    end
    stubs = {
      device: device, run: run, command: command,
      stop_build_daemons: -> { events << [:stop_build_daemons] },
      boot_device: ->(id) { events << [:boot_device, id] },
      owned_simulator_runtime: ->(id, _) { events << [:owned_simulator_runtime, id]; { "simulator" => id } },
      views: ->(*) { events << [:views]; [{}, {}] },
      recovery: ->(*) { events << [:recovery] }
    }
    validation = {
      validate_embed: ->(*) { events << [:validate_embed]; "10 executed" },
      validate: ->(*) { events << [:validate]; {} }
    }
    with_constants(App, ROOT: root, APP: app, PHOTO_FIXTURE: photo) do
      substitute(App, **stubs) do
        substitute(Results, **validation) { App.exercise("runtime", build) }
      end
    end
    assert_equal [
      [:device, "positive", false], [:run, "build-for-testing", 0], [:stop_build_daemons],
      [:validate_embed], [:boot_device, "udid-positive"], [:command, %w[xcrun simctl list]],
      [:owned_simulator_runtime, "udid-positive"], [:command, %w[xcrun simctl addmedia]],
      [:run, "test-without-building", 0], [:views], [:validate], [:recovery]
    ], events
  end

  def test_main_runs_exercise_and_replacements_without_mutations
    root = scratch
    events = []
    command = lambda do |*args|
      case args.take(4)
      when %w[xcrun simctl list runtimes]
        JSON.generate("runtimes" => [{
          "isAvailable" => true, "identifier" => "com.apple.CoreSimulator.SimRuntime.iOS-26-5", "version" => "26.5"
        }])
      when ["git", "rev-parse", "HEAD^{tree}"]
        "a" * 40
      else
        flunk("unexpected command #{args.inspect}")
      end
    end
    run = lambda do |args, log|
      events << [:run, args.first, log.basename.to_s]
      log.write("ok")
      0
    end
    with_env("RUNNER_TEMP" => root.to_s) do
      with_constants(App, ROOT: root, APP: root / "installed") do
        substitute(App, command: command, run: run,
                        exercise: ->(*) { events << [:exercise] },
                        exercise_replacements: ->(*) { events << [:exercise_replacements] }) { App.main }
      end
    end
    assert_equal [[:run, "xcodebuild", "project.log"], [:exercise], [:exercise_replacements]], events
  end
end
