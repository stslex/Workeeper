# frozen_string_literal: true

require_relative "ios_app_results"

module IosReplacementDestination
  extend IosCommands
  extend self

  def eligible_destination(inventory, udid)
    eligible = false
    inventory.lines.any? do |line|
      line = line.strip
      if line.end_with?(":")
        eligible = line.start_with?("Available destinations for ", "Destinations compatible with ")
        next false
      end
      next false unless eligible && line.start_with?("{") && line.end_with?("}")
      fields = line[1...-1].partition(", name:").first.split(",").grep(/:/).to_h do |field|
        field.split(":", 2).map(&:strip)
      end
      fields["platform"] == "iOS Simulator" && fields["id"] == udid
    end
  end

  def wait_for_destination(udid, plan, directory, deadline)
    simctl = ["xcrun", "simctl", "list", "devices", udid, "-j"]
    xcode = ["xcodebuild", "-xctestrun", plan.to_s, "-destination", "platform=iOS Simulator,id=#{udid}",
             "-showdestinations", "test-without-building"]
    (directory / "destination.jsonl").open("wx") do |log|
      log.sync = true
      probe = lambda do |args, limit|
        remaining = deadline - monotonic
        next if remaining <= 0
        code, output = capture(args, timeout: [limit, remaining].min, env: { "LC_ALL" => "C" })
        log.puts JSON.generate(command: args, time: Time.now.to_f, exit: code, output: output)
        output if code == 0
      end
      while monotonic < deadline
        inventory = probe.call(simctl, 45)
        destinations = probe.call(xcode, 120)
        if inventory && !inventory.empty? && destinations
          booted = JSON.parse(inventory).fetch("devices").values.flatten.any? do |device|
            device.values_at("udid", "state", "isAvailable") == [udid, "Booted", true]
          end
          return if booted && eligible_destination(destinations, udid)
        end
        sleep((deadline - monotonic).clamp(0, 2))
      end
    end
    raise "Unresolved XCTest destination #{udid} for #{plan.basename}. See destination.jsonl"
  end
end
