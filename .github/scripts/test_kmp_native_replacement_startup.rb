# frozen_string_literal: true

require_relative "ios_test_support"
require "ios_replacement_crashes"
require "run_ios_app"

class ReplacementStartupTest < IosEvidenceTest
  Runner = IosReplacementCrashes
  App = RunIosApp
  DeploymentReached = Class.new(StandardError)
  FixtureBuildReached = Class.new(StandardError)

  def setup
    @root = scratch
    @device = "owned-device"
    @token = "case-token"
    @data = @root / @device / "C224D510-A392-4A27-9F23-630933B4E8C9"
    @handshake = @data / "Library/Caches" / "PhaseNine-#{@token}"
    @handshake.mkpath
    @elapsed = 0
    @markers = {}
  end

  def advance(seconds)
    @elapsed += seconds
    flunk "startup exceeded both budgets" if @elapsed >= 650
    @markers.delete_if do |stage, ready|
      next false if @elapsed < ready

      (@handshake / "#{stage}.ready").write(@token)
      true
    end
  end

  def coordinate(error_class, reason, &runner_data)
    requests = []
    lookup = lambda do |args, timeout:, merge_stderr: true, **_options|
      flunk "container lookup must exclude stderr" if merge_stderr
      requests << [args, timeout]
      flunk "container lookup did not terminate" if requests.size > 10_000
      [0, (runner_data ? runner_data.call : @data).to_s]
    end
    deployment = lambda do |udid|
      assert_equal @device, udid
      raise DeploymentReached, "measuring installed baseline"
    end
    output, = capture_io do
      substitute(Runner, monotonic: -> { @elapsed }, sleep: method(:advance),
                         capture: lookup, deployment: deployment) do
        error = assert_raises(*Array(error_class)) do
          Runner.coordinate(XcodeProcess.new, @root, @device, "run-nonce", @token, "source", "Warm", @root, 0)
        end
        assert_equal reason, error.message
      end
    end
    expected = ["xcrun", "simctl", "get_app_container", @device, Runner::RUNNER, "data"]
    assert_equal [[expected, 5]], requests.uniq
    output.lines.map(&:chomp).grep(/XCTRunner data container/)
  end

  def test_placeholder_rotates_to_final_runner_then_pins_at_startup_marker
    placeholder = @data.dirname / "25019CEE-A2E0-45F2-A1DF-8B8F286E6B60"
    placeholder.mkdir
    @markers = { "runner-started" => 2, "deployed" => 5 }
    observed = []
    messages = coordinate(DeploymentReached, "measuring installed baseline") do
      refute_includes observed, @data, "runner container looked up after its startup marker"
      directory = @elapsed < 2 ? placeholder : @data
      observed << directory
      directory
    end
    assert_equal placeholder, observed.first
    assert_equal @data, observed.last
    assert_in_delta 5, @elapsed, 0.3
    assert_equal [
      "Warm observed XCTRunner data container #{placeholder.basename} on #{@device}",
      "Warm observed XCTRunner data container #{@data.basename} on #{@device}",
      "Warm accepted XCTRunner data container #{@data.basename} on #{@device}"
    ], messages
  end

  def test_delayed_runner_gets_a_separate_fixture_window
    @markers = { "runner-started" => 300, "deployed" => 460 }
    messages = coordinate(DeploymentReached, "measuring installed baseline")
    assert_in_delta 460, @elapsed, 0.3
    assert_equal [
      "Warm observed XCTRunner data container #{@data.basename} on #{@device}",
      "Warm accepted XCTRunner data container #{@data.basename} on #{@device}"
    ], messages
  end

  def test_missing_deployment_marker_expires_after_runner_start
    @markers = { "runner-started" => 175 }
    coordinate(RuntimeError, "fixture deployment readiness")
    assert_in_delta 175 + 180, @elapsed, 0.5
  end

  def test_deployment_marker_alone_cannot_bypass_runner_start
    @markers = { "deployed" => 2 }
    coordinate(RuntimeError, "XCTest runner startup")
    assert_in_delta 360, @elapsed, 0.3
  end

  def test_runner_startup_respects_remaining_budget_from_started
    @elapsed = 355
    coordinate(RuntimeError, "XCTest runner startup")
    assert_in_delta 360, @elapsed, 0.3
  end

  def trial
    views = ->(*) { flunk("trial should have failed before reading XCTest results") }
    Runner.trial(@device, @root, plan_for(@root), @root, "nonce", "tree", "Warm", views)
  end

  def test_trial_decouples_destination_wait_budget_from_runner_startup_budget
    now = 100.0
    observed = {}
    wait = lambda do |_udid, _plan, _dir, deadline|
      observed[:deadline] = deadline
      now += 210
    end
    launch = lambda do |_args, _log|
      observed[:launch] = now
      XcodeProcess.new
    end
    stop = lambda do |*args|
      observed[:started] = args.last
      raise "stop-after-coordinate"
    end
    substitute(Runner, monotonic: -> { now }, wait_for_destination: wait, start_xcodebuild: launch, coordinate: stop) do
      rejects(/\Astop-after-coordinate\z/) { trial }
    end
    assert_equal 100.0 + Runner::STARTUP_SECONDS, observed[:deadline]
    assert_equal 310.0, observed[:launch]
    assert_equal 310.0, observed[:started]
  end

  def test_fixture_build_selects_the_assigned_ios_simulator
    devices = []
    assigned = lambda do |label, runtime, boot: true, &block|
      devices << [label, runtime, boot]
      block.call(@device)
    end
    build = lambda do |args, _log|
      assert_equal "xcodebuild", args.first
      assert_equal "build-for-testing", args.last
      assert_equal "platform=iOS Simulator,id=#{@device}", args.fetch(args.index("-destination") + 1)
      raise FixtureBuildReached
    end
    substitute(App, device: assigned, run: build) do
      assert_raises(FixtureBuildReached) do
        App.exercise_replacements("runtime", @root, @root / "evidence", "tree")
      end
    end
    assert_equal [["replacement-build", "runtime", false]], devices
  end

  def test_exercise_replacements_builds_shutdown_stops_daemons_then_boots_case_simulators
    events = []
    points = ["Warm", *PHASES.keys]
    owned = lambda do |label, runtime, boot: true, &block|
      assert_equal "runtime", runtime
      events << [:enter, label, boot]
      begin
        block.call("udid-#{label}")
      ensure
        events << [:exit, label]
      end
    end
    build = lambda do |args, log|
      events << [:run, args.first, args.last]
      log.write("build ok")
      products = @root / "replacement/Build/Products"
      products.mkpath
      (products / "Workeeper.xctestrun").write("plan")
      0
    end
    fake_trial = lambda do |udid, _app, _plan, _dir, _nonce, _tree, point, _views|
      events << [:trial, point, udid]
      next { "barrier" => {}, "timeout" => {}, "successor" => {}, "live_rows" => [] } if point == "Warm"

      { "point" => point }
    end
    validate = ->(_log) { "100 actionable tasks: 100 executed" }
    stop = -> { events << [:stop_build_daemons] }
    capture_io do
      substitute(App, device: owned, run: build, stop_build_daemons: stop) do
        substitute(IosAppResults, validate_embed: validate) do
          substitute(Runner, trial: fake_trial, validate_crash_cases: ->(*) {}) do
            App.exercise_replacements("runtime", @root, @root / "evidence", "tree")
          end
        end
      end
    end
    expected = [
      [:enter, "replacement-build", false], [:run, "xcodebuild", "build-for-testing"],
      [:exit, "replacement-build"], [:stop_build_daemons]
    ]
    points.each do |point|
      expected << [:enter, "replacement-#{point}", true]
      expected << [:trial, point, "udid-replacement-#{point}"]
      expected << [:exit, "replacement-#{point}"]
    end
    assert_equal expected, events
  end

  def test_startup_marker_with_wrong_token_is_rejected
    (@handshake / "runner-started.ready").write("#{@token}\n")
    messages = coordinate([ArgumentError, RuntimeError], "wrong test runner checkpoint")
    assert_empty messages.grep(/accepted XCTRunner data container/)
  end

  def test_xcode_interrupt_timeout_retains_primary_failure
    process = XcodeProcess.new(nil, interrupt_timeout: true)
    observed = []
    launch = lambda do |args, _log|
      observed << args
      process
    end
    stop = ->(*) { raise "fixture deployment readiness" }
    substitute(Runner, wait_for_destination: ->(*) {}, start_xcodebuild: launch, coordinate: stop) do
      rejects(/\Afixture deployment readiness\z/) { trial }
    end
    assert_equal 1, observed.size
    args = observed.first
    assert_equal "xcodebuild", args.first
    assert_equal "test-without-building", args.last
    assert_equal "platform=iOS Simulator,id=#{@device}", args.fetch(args.index("-destination") + 1)
    assert_equal [Signal.list["INT"], Signal.list["KILL"]], process.signals.map { |signal| signal_number(signal) }
    assert_equal [60, 10], process.waits
    assert_includes (@root / "test.log").read, "timed out"
    assert_equal(-Signal.list["KILL"], JSON.parse((@root / "xcode-exit.json").read))
  end
end
