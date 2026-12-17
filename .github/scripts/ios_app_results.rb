# frozen_string_literal: true

require "digest"
require "json"
require "open3"
require "pathname"
require "securerandom"
require "timeout"

module IosAppResults
  HOST = "WorkeeperTests/HostWindowTests/testSharedRootIsAttachedToKeyWindow"
  PERSISTENCE = "WorkeeperUITests/TrainingPersistenceTests/testTemplateSurvivesProcessRelaunch"
  PHOTO = "WorkeeperUITests/WorkeeperMediaUITests/testPickedImageSurvivesRelaunchInPreviewAndViewer"
  RECOVERY = "WorkeeperUITests/TrainingPersistenceTests/testStartupOpensExpectedSurface"
  REQUIRED = [HOST, PERSISTENCE, PHOTO, RECOVERY,
              "WorkeeperUITests/WorkeeperMediaUITests/testDeniedCameraCanOpenAppSettings",
              "WorkeeperUITests/WorkeeperMediaUITests/testSettingsHandsPrivacyLinkToSafari",
              "WorkeeperTests/HostWindowTests/testInstalledSharedAndFeatureResources",
              "WorkeeperTests/HostWindowTests/testImageReplacementAndSandboxRelocation",
              "WorkeeperTests/HostWindowTests/testUnavailableCameraAndRetiredPresenterFinishOnce"].freeze

  def self.cases(nodes)
    nodes.flat_map do |node|
      children = cases(node.fetch("children", []))
      if node.fetch("nodeType") == "Test Case"
        prefix = "test://com.apple.xcode/Workeeper/"
        identity = node.fetch("nodeIdentifierURL")
        raise ArgumentError, "test belongs to another product" unless identity.start_with?(prefix)
        children.unshift([identity.delete_prefix(prefix), node.fetch("result")])
      end
      children
    end
  end

  def self.validate(summary, hierarchy, device, required = REQUIRED)
    configs = summary.fetch("devicesAndConfigurations")
    unless configs.size == 1 && hierarchy["devices"] == [configs.first["device"]]
      raise ArgumentError, "unexpected test destinations"
    end
    actual = configs.first.fetch("device")
    unless actual.values_at("deviceId", "architecture", "platform") == [device, "arm64", "iOS Simulator"]
      raise ArgumentError, "wrong app simulator"
    end
    observed = cases(hierarchy.fetch("testNodes"))
    results = observed.to_h
    unless results.size == observed.size && observed.size == summary["totalTestCount"]
      raise ArgumentError, "XCTest count/identity mismatch"
    end
    raise ArgumentError, "skipped or expected failures" unless summary.values_at("skippedTests", "expectedFailures") == [0, 0]
    unless summary.values_at("result", "failedTests", "passedTests") == ["Passed", 0, observed.size] &&
           (required.to_a - results.keys).empty? && results.values.all? { |s| s == "Passed" }
      raise ArgumentError, "installed suite did not pass all identities"
    end
    results
  end

  def self.validate_embed(log)
    command = "Workeeper Gradle :app:ios:embedAndSignAppleFrameworkForXcode -PciVerification=true --build-cache --console=plain"
    raise ArgumentError, "wrong Xcode Gradle invocation" unless log.include?(command)
    %w[linkDebugFrameworkIosSimulatorArm64 assembleDebugAppleFrameworkForXcodeIosSimulatorArm64
       syncComposeResourcesForIos].each do |task|
      unless log.match?(/^> Task :app:ios:#{task}(?: (?:UP-TO-DATE|FROM-CACHE))?$/)
        raise ArgumentError, "missing framework or resources task: #{task}"
      end
    end
    raise ArgumentError, "Gradle embed build did not succeed" unless log.match?(/^BUILD SUCCESSFUL\b/)
    summaries = log.scan(/^\d+ actionable tasks: [^\n]+$/)
    raise ArgumentError, "missing or ambiguous Gradle summary" unless summaries.size == 1
    summaries.first
  end
end

module IosCommands
  def monotonic
    Process.clock_gettime(Process::CLOCK_MONOTONIC)
  end

  def digest(path)
    Digest::SHA256.file(path).hexdigest
  end

  def uuid
    SecureRandom.uuid
  end

  def command(*args)
    output, status = Open3.capture2(*args.map(&:to_s))
    raise "#{args.first} exited #{status.exitstatus}" unless status.success?
    output.strip
  end

  def capture(argv, timeout:, env: {}, merge_stderr: true, binary: false)
    output = +"".b
    status = nil
    mode = merge_stderr ? :popen2e : :popen2
    options = { pgroup: true }
    options[:err] = File::NULL unless merge_stderr
    Open3.public_send(mode, env, *argv.map(&:to_s), **options) do |stdin, stream, wait|
      stdin.close
      begin
        Timeout.timeout(timeout) do
          begin
            loop { output << stream.readpartial(16_384) }
          rescue EOFError
            # Collect exit status after the last output bytes.
          end
          result = wait.value
          status = result.exitstatus || -result.termsig
        end
      rescue Timeout::Error
        begin
          Process.kill("KILL", -wait.pid)
        rescue Errno::ESRCH
          # The command exited at the deadline.
        end
      end
    end
    [status, binary ? output : output.force_encoding(Encoding::UTF_8).scrub]
  end
end
