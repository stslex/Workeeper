#!/usr/bin/env ruby
# SPDX-License-Identifier: GPL-3.0-only
require "digest"
require "json"
require "open3"
require "optparse"
require "pathname"

module PrepareAvd
  extend self
  IMAGES = { 30 => "system-images;android-30;android-wear;arm64-v8a",
             36 => "system-images;android-36;android-wear-signed;arm64-v8a" }.freeze

  def configure(config, dp)
    values = config.readlines(chomp: true).select { |line| line.include?("=") }.to_h { |line| line.split("=", 2) }
    values.merge!(
      "hw.lcd.width" => (dp * 2).to_s, "hw.lcd.height" => (dp * 2).to_s,
      "hw.lcd.density" => "320", "hw.lcd.circular" => "true",
      "hw.ramSize" => "1536", "hw.cpu.ncore" => "2", "hw.rotaryInput" => "yes",
      "hw.gpu.enabled" => "yes", "hw.gpu.mode" => "auto", "hw.keyboard" => "yes",
      "disk.dataPartition.size" => "2G", "hw.sdCard" => "no",
      "showDeviceFrame" => "no", "skin.name" => "#{dp * 2}x#{dp * 2}",
      "skin.dynamic" => "yes", "fastboot.forceColdBoot" => "yes",
      "fastboot.forceFastBoot" => "no", "firstboot.saveToLocalSnapshot" => "no"
    )
    values.delete("skin.path")
    config.write(values.sort.map { |key, value| "#{key}=#{value}\n" }.join)
  end

  def main(argv)
    sdk = home = api = dp = nil
    options = OptionParser.new do |parser|
      parser.on("--sdk DIR") { |s| sdk = Pathname(s) }
      parser.on("--avd-home DIR") { |s| home = Pathname(s) }
      parser.on("--api API", /\A(?:30|36)\z/) { |s| api = s.to_i }
      parser.on("--dp DP", /\A(?:192|240)\z/) { |s| dp = s.to_i }
    end
    abort options.to_s unless options.parse(argv).empty? && sdk && home && api && dp
    sdk = sdk.realpath
    home.mkpath
    home = home.realpath
    name = "workeeper_acceptance_api#{api}_#{dp}_round"
    path = home / "#{name}.avd"
    if [path, home / "#{name}.ini", home / "#{name}.json"].any? { |file| file.exist? || file.symlink? }
      abort "Already exists, left untouched: #{path}"
    end
    image = IMAGES.fetch(api)
    source = sdk.join(*image.split(";")) / "source.properties"
    abort "Install the official SDK package first: #{image}" unless source.file?
    disk, status = Open3.capture2("df", "-Pk", home.to_s)
    abort "Unable to determine free space" unless status.success?
    if Integer(disk.lines.last.split.fetch(3), 10) < 3 * 1024**2
      abort "Less than 3 GiB free. Existing artifacts will not be removed"
    end
    env = { "ANDROID_AVD_HOME" => home.to_s, "ANDROID_SDK_ROOT" => sdk.to_s }
    out, err, status = Open3.capture3(env, (sdk / "cmdline-tools/latest/bin/avdmanager").to_s, "create", "avd",
                                     "--name", name, "--path", path.to_s, "--package", image,
                                     "--device", "wearos_small_round", stdin_data: "no\n")
    abort(out + err) unless status.success?

    config = path / "config.ini"
    abort "Unsafe AVD config" if config.symlink? || path.symlink?
    configure(config, dp)
    record = {
      "name" => name, "api" => api, "screen_dp" => dp, "density_dpi" => 320, "circular" => true,
      "avd_home" => home.to_s, "image" => image, "image_properties" => source.read,
      "config_sha256" => Digest::SHA256.file(config.to_s).hexdigest,
      "start" => [(sdk / "emulator/emulator").to_s, "-avd", name, "-no-window", "-no-snapshot",
                  "-no-boot-anim", "-no-audio", "-gpu", "host", "-port", "5580"]
    }
    receipt = JSON.pretty_generate(record)
    (home / "#{name}.json").open("wx") { |file| file.puts receipt }
    puts receipt
  end
end

PrepareAvd.main(ARGV) if $PROGRAM_NAME == __FILE__
