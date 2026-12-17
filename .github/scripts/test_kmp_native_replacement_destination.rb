# frozen_string_literal: true

require_relative "ios_test_support"
require "ios_replacement_destination"

class ReplacementDestinationTest < IosEvidenceTest
  Destination = IosReplacementDestination
  UDID = "CAB4E1F4-1C7C-4CD4-ADA6-7A8B6169BBE0"
  PLACEHOLDER = "{ platform:iOS Simulator, id:dvtdevice-DVTiOSDeviceSimulatorPlaceholder-iphonesimulator:placeholder, name:Any iOS Simulator Device }"
  ASSIGNED = "{ platform:iOS Simulator, arch:arm64, id:#{UDID}, OS:26.5, name:Warm }"
  HEADER = 'Destinations compatible with the "Workeeper" scheme:'
  AVAILABLE = 'Available destinations for the "Workeeper" scheme:'

  def probe(deadline: 4, booted: true, sim_duration: 0, &xcode)
    @now = 0
    @timeouts = []
    @root = scratch
    plan = @root / "Warm.xctestrun"
    device = { "udid" => UDID, "state" => booted ? "Booted" : "Shutdown", "isAvailable" => true }
    inventory = JSON.generate("devices" => { "com.apple.CoreSimulator.SimRuntime.iOS-26-5" => [device] })
    execute = lambda do |args, timeout:, **_options|
      @timeouts << [args.first, timeout]
      assert_operator @timeouts.size, :<=, 20, "destination probe did not terminate"
      if args.first == "xcrun"
        assert_equal ["xcrun", "simctl", "list", "devices", UDID, "-j"], args
        @now += sim_duration
        [0, inventory]
      else
        assert_equal [
          "xcodebuild", "-xctestrun", plan.to_s, "-destination", "platform=iOS Simulator,id=#{UDID}",
          "-showdestinations", "test-without-building"
        ], args
        xcode.call
      end
    end
    substitute(Destination, capture: execute, monotonic: -> { @now }, sleep: ->(s) { @now += s }) do
      Destination.wait_for_destination(UDID, plan, @root, deadline)
    end
  end

  def xcode_log
    (@root / "destination.jsonl").readlines.map { |line| JSON.parse(line) }.select do |row|
      row.fetch("command").first == "xcodebuild"
    end
  end

  def test_generic_then_eligible_same_plan_and_device
    states = ["#{HEADER}\n#{PLACEHOLDER}", "#{HEADER}\n#{ASSIGNED}"]
    replies = states.dup
    probe { [0, replies.shift || flunk("unexpected third Xcode probe")] }
    assert_equal states, xcode_log.map { |row| row.fetch("output") }
  end

  def test_absent_or_ineligible_destination_cannot_substitute_for_case
    other = ASSIGNED.sub(UDID, "AA84D3EE-E391-4DFB-B568-42D90EBC23D3")
    [
      [AVAILABLE, 'Ineligible destinations for the "Workeeper" scheme:'],
      [HEADER, 'Destinations incompatible with the "Workeeper" scheme:']
    ].each do |header, ineligible|
      listing = [header, PLACEHOLDER, other, ineligible, ASSIGNED].join("\n")
      rejects(/#{UDID}/, header) { probe { [0, listing] } }
      assert Destination.eligible_destination("#{header}\n#{ASSIGNED}", UDID), header
    end
  end

  def test_xcode_listing_cannot_substitute_for_a_booted_case_device
    rejects(/#{UDID}/) { probe(booted: false) { [0, "#{AVAILABLE}\n#{ASSIGNED}"] } }
  end

  def test_slow_showdestinations_exceeds_20_seconds_with_expected_timeouts
    probe(deadline: 360, sim_duration: 1) do
      @now += 25
      [0, "#{HEADER}\n#{ASSIGNED}"]
    end
    assert_equal [["xcrun", 45], ["xcodebuild", 120]], @timeouts
  end

  def test_warning_does_not_change_the_container_and_truncated_utf8_is_loggable
    cmd = [RbConfig.ruby, "-e", 'warn "diagnostic"; puts "/data"']
    assert_equal [0, "/data\n"], Destination.capture(cmd, timeout: 10, merge_stderr: false)
    code, output = Destination.capture([RbConfig.ruby, "-e", "STDOUT.write(195.chr)"], timeout: 10)
    assert_equal 0, code
    assert_equal "\uFFFD", JSON.parse(JSON.generate(output))
  end

  def test_binary_capture_preserves_raw_bytes_and_distinguishes_signals_from_timeout
    cmd = [RbConfig.ruby, "-e", 'STDOUT.sync = true; STDOUT.write(195.chr); Process.kill("TERM", Process.pid)']
    assert_equal [-Signal.list.fetch("TERM"), "\xC3".b], Destination.capture(cmd, timeout: 10, binary: true)
    assert_nil Destination.capture([RbConfig.ruby, "-e", "sleep 30"], timeout: 0.1).first
  end

  def test_per_call_timeouts_clamp_to_remaining_budget
    probe(deadline: 10, sim_duration: 3) { [0, "#{HEADER}\n#{ASSIGNED}"] }
    assert_equal [["xcrun", 10], ["xcodebuild", 7]], @timeouts
  end

  def test_timeout_expired_logs_null_exit_and_retries_until_eligible
    calls = 0
    probe(deadline: 360) do
      calls += 1
      if calls == 1
        @now += 120
        [nil, "partial\n"]
      else
        [0, "#{HEADER}\n#{ASSIGNED}"]
      end
    end
    assert_equal 2, calls
    timed_out, retried = xcode_log
    assert_nil timed_out.fetch("exit")
    assert_equal "partial\n", timed_out.fetch("output")
    assert_equal 0, retried.fetch("exit")
  end
end
