# frozen_string_literal: true

require "minitest/autorun"
require "digest"
require "fileutils"
require "json"
require "pathname"
require "securerandom"
require "timeout"
require "tmpdir"

$LOAD_PATH.unshift(__dir__) unless $LOAD_PATH.include?(__dir__)

# Replace just the IO boundary. Restore each method even after a failed assertion.
class IosEvidenceTest < Minitest::Test
  CHECKPOINTS = {
    "deployed" => "relaunch",
    "before-acknowledgement" => "unacknowledged_launch",
    "post-acknowledgement" => "intermediate_launch",
    "post-write" => "post_write"
  }.freeze
  PHASES = {
    "Prepared" => %w[Prepared A A],
    "Renamed" => %w[Prepared B A],
    "Committed" => %w[Committed B B],
    "Delivered" => %w[Finalized B B]
  }.freeze

  def substitute(receiver, **replacements)
    target = receiver.singleton_class
    originals = {}
    replacements.each do |name, replacement|
      original = target.instance_method(name)
      originals[name] = original.owner == target ? original : nil
      target.define_method(name) do |*args, **kwargs, &block|
        kwargs.empty? ? replacement.call(*args, &block) : replacement.call(*args, **kwargs, &block)
      end
    end
    yield
  ensure
    originals.reverse_each do |name, original|
      target.remove_method(name)
      target.define_method(name, original) if original
    end
  end

  def with_constants(receiver, **values)
    originals = values.to_h { |name, _| [name, receiver.const_get(name, false)] }
    values.each do |name, value|
      receiver.send(:remove_const, name)
      receiver.const_set(name, value)
    end
    yield
  ensure
    originals.each do |name, value|
      receiver.send(:remove_const, name)
      receiver.const_set(name, value)
    end
  end

  def with_env(changes)
    previous = changes.keys.to_h { |key| [key, ENV[key]] }
    ENV.update(changes)
    yield
  ensure
    ENV.update(previous)
  end

  def rejects(reason = nil, label = nil, &block)
    error = assert_raises(ArgumentError, RuntimeError, label || "", &block)
    assert_match(reason, error.message, label) if reason
    error
  end

  def scratch
    @scratch ||= []
    path = Pathname(Dir.mktmpdir("workeeper-ios-")).realpath
    @scratch << path
    path
  end

  def teardown
    Array(@scratch).reverse_each { |path| FileUtils.remove_entry(path) }
    super
  end

  def evidence(udid, identities)
    device = { "deviceId" => udid, "architecture" => "arm64", "platform" => "iOS Simulator" }
    summary = {
      "devicesAndConfigurations" => [{ "device" => device }], "result" => "Passed",
      "totalTestCount" => identities.size, "passedTests" => identities.size,
      "failedTests" => 0, "expectedFailures" => 0, "skippedTests" => 0
    }
    nodes = identities.sort.map do |identity|
      {
        "nodeType" => "Test Case", "result" => "Passed",
        "nodeIdentifierURL" => "test://com.apple.xcode/Workeeper/#{identity}"
      }
    end
    [summary, { "devices" => [device], "testNodes" => nodes }]
  end

  def rows(labels, nonce)
    labels.map { |label| ["#{label} training #{nonce}", "#{label} exercise #{nonce}"] }.sort
  end

  def plan_for(root)
    plan = root / "plan.xctestrun"
    plist = <<~XML
      <?xml version="1.0" encoding="UTF-8"?>
      <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
      <plist version="1.0"><dict>%s</dict></plist>
    XML
    plan.write(plist % "<key>ui</key><dict><key>IsUITestBundle</key><true/></dict>")
    info = "<key>CFBundleIdentifier</key><string>io.github.stslex.workeeper.dev</string>" \
           "<key>CFBundleExecutable</key><string>Workeeper</string>"
    (root / "Info.plist").write(plist % info)
    plan
  end

  def signal_number(signal)
    return signal if signal.is_a?(Integer)

    Signal.list.fetch(signal.to_s.delete_prefix("SIG"))
  end

  class XcodeProcess
    attr_reader :signals, :waits

    def initialize(status = nil, interrupt_timeout: false)
      @status = status
      @interrupt_timeout = interrupt_timeout
      @signals = []
      @waits = []
    end

    def poll
      @status
    end

    def send_signal(signal)
      @signals << signal
    end

    def wait(timeout)
      @waits << timeout
      raise Timeout::Error, "timed out" if @interrupt_timeout && timeout == 60

      @status = -Signal.list["KILL"]
    end
  end
end
