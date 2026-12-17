#!/usr/bin/env ruby
# SPDX-License-Identifier: GPL-3.0-only
# Capture the four Wear store screenshots from synthetic data on an isolated 240dp AVD.
require "digest"
require "json"
require "open3"
require "optparse"
require "pathname"
require "zlib"

module StoreScreenshots
  extend self
  PACKAGE = "io.github.stslex.workeeper"
  ACTIVITY = "#{PACKAGE}/#{PACKAGE}.wear.MainActivity"
  RECEIVER = "#{PACKAGE}/#{PACKAGE}.wear.runtime.AcceptanceScenarioReceiver"
  TILE_SERVICE = "#{PACKAGE}/#{PACKAGE}.wear.tile.WorkoutTileService"
  SCREEN_PX = 480
  REPS_CARD = %w[369 197].freeze
  SETTLE_S = 3
  PNG = "\x89PNG\r\n\x1a\n".b.freeze

  class Device
    def initialize(adb, serial)
      @base = [adb, "-s", serial]
    end

    def command(*args)
      out, err, status = Open3.capture3(*@base, *args, binmode: true)
      abort "ADB failed: #{err}" unless status.success?
      out
    end

    def shell(*args)
      command("shell", *args).force_encoding("UTF-8").strip
    end

    def launch_fixture(fixture)
      shell("am", "force-stop", PACKAGE)
      out = shell("am", "start", "-W", "-n", ACTIVITY, "--es", "wear_surface_fixture", fixture)
      abort "Launching fixture #{fixture} failed: #{out}" unless out.include?("Status: ok")
      sleep(SETTLE_S)
    end

    def scenario(name)
      out = shell("am", "broadcast", "-n", RECEIVER, "-a", "#{PACKAGE}.wear.ACCEPTANCE_SCENARIO",
                  "--es", "scenario", name)
      abort "Scenario #{name} not acknowledged: #{out}" unless out.include?(%Q(result=-1, data="accepted:#{name}"))
      sleep(SETTLE_S)
    end

    def awake_capture
      # Check wakefulness after settling so ambient captures cannot pass as interactive.
      shell("input", "keyevent", "KEYCODE_WAKEUP")
      sleep(SETTLE_S)
      abort "The display is not awake" unless shell("dumpsys", "power").include?("mWakefulness=Awake")
      command("exec-out", "screencap", "-p")
    end
  end

  def paeth(left, up, upper_left)
    estimate = left + up - upper_left
    pa = (estimate - left).abs
    pb = (estimate - up).abs
    pc = (estimate - upper_left).abs
    return left if pa <= pb && pa <= pc
    pb <= pc ? up : upper_left
  end

  def unfilter(data, width, height, bpp)
    stride = width * bpp
    abort "Wrong decoded PNG length" unless data.bytesize == height * (stride + 1)
    out = "".b
    previous = "\x00".b * stride
    height.times do |y|
      offset = y * (stride + 1)
      kind = data.getbyte(offset)
      row = data.byteslice(offset + 1, stride)
      stride.times do |x|
        left = x >= bpp ? row.getbyte(x - bpp) : 0
        up = previous.getbyte(x)
        upper_left = x >= bpp ? previous.getbyte(x - bpp) : 0
        predictor = case kind
                    when 0 then 0
                    when 1 then left
                    when 2 then up
                    when 3 then (left + up) >> 1
                    when 4 then paeth(left, up, upper_left)
                    else abort "Unknown PNG filter #{kind}"
                    end
        row.setbyte(x, (row.getbyte(x) + predictor) & 255)
      end
      out << row
      previous = row
    end
    out
  end

  def chunk(name, body)
    [body.bytesize].pack("N") + name + body + [Zlib.crc32(name + body)].pack("N")
  end

  def rgba_png_to_rgb(data)
    abort "screencap did not return a PNG" unless data.start_with?(PNG)
    offset = PNG.bytesize
    header = nil
    idat = "".b
    while offset < data.bytesize
      length, name = data.byteslice(offset, 8).unpack("Na4")
      abort "Truncated PNG chunk" if !length || offset + length + 12 > data.bytesize
      body = data.byteslice(offset + 8, length)
      crc = data.byteslice(offset + length + 8, 4).unpack1("N")
      abort "Corrupt PNG chunk" unless Zlib.crc32(name + body) == crc
      header = body.unpack("N2C5") if name == "IHDR"
      idat << body if name == "IDAT"
      offset += 12 + length
    end
    width, height, depth, color, compression, filter, interlace = header
    unless [depth, color, compression, filter, interlace] == [8, 6, 0, 0, 0]
      abort "Unexpected screencap format: depth #{depth}, colour type #{color}, interlace #{interlace}"
    end
    pixels = unfilter(Zlib::Inflate.inflate(idat), width, height, 4)
    raw = "".b
    height.times do |y|
      raw << 0
      width.times do |x|
        index = (y * width + x) * 4
        abort "screencap contains non-opaque pixels" unless pixels.getbyte(index + 3) == 255
        raw << pixels.byteslice(index, 3)
      end
    end
    rgb = PNG + chunk("IHDR", [width, height, 8, 2, 0, 0, 0].pack("N2C5")) +
          chunk("IDAT", Zlib::Deflate.deflate(raw, 9)) + chunk("IEND", "".b)
    [rgb, [width, height]]
  end

  def capture(device)
    shots = []
    device.launch_fixture("refresh_required")
    device.scenario("refresh")
    shots << ["active controller: refresh_required + refresh", device.awake_capture]
    device.shell("input", "tap", *REPS_CARD)
    shots << ["reps editor opened from that controller", device.awake_capture]
    added = device.shell("am", "broadcast", "-a", "com.google.android.wearable.app.DEBUG_SURFACE",
                         "--es", "operation", "add-tile", "--ecn", "component", TILE_SERVICE)
    index = added[/Index=\[(\d+)\]/, 1]
    abort "Adding the system Tile failed: #{added}" unless index
    device.shell("input", "keyevent", "KEYCODE_WAKEUP")
    device.shell("am", "broadcast", "-a", "com.google.android.wearable.app.DEBUG_SYSUI",
                 "--es", "operation", "show-tile", "--ei", "index", index)
    sleep(SETTLE_S)
    shots << ["system Tile at carousel index #{index} for that session", device.awake_capture]
    device.launch_fixture("complete")
    shots << ["workout complete: complete", device.awake_capture]
    shots
  end

  def main(argv)
    adb = serial = output = nil
    options = OptionParser.new do |parser|
      parser.on("--adb FILE") { |s| adb = s }
      parser.on("--serial SERIAL") { |s| serial = s }
      parser.on("--output DIR") { |s| output = Pathname(s) }
    end
    abort options.to_s unless options.parse(argv).empty? && adb && serial && output
    abort "#{output} is not empty" if output.exist? && !output.children.empty?
    device = Device.new(adb, serial)
    size = device.shell("wm", "size")
    unless size.include?("Physical size: #{SCREEN_PX}x#{SCREEN_PX}")
      abort "Expected a #{SCREEN_PX}x#{SCREEN_PX} display (240dp at 320dpi), got: #{size}"
    end
    package = device.shell("dumpsys", "package", PACKAGE)
    version = package.scan(/(versionCode|versionName)=(\S+)/).to_h
    abort "#{PACKAGE} is not the installed Wear store build: #{version}" unless version["versionName"].to_s.end_with?("-wear")
    shots = capture(device)

    output.mkpath
    properties = %w[ro.build.fingerprint ro.build.version.sdk persist.sys.locale]
    record = {
      "device" => properties.to_h { |key| [key, device.shell("getprop", key)] },
      "display" => { "size" => size, "density" => device.shell("wm", "density") },
      "package" => { "name" => PACKAGE }.merge(version),
      "files" => []
    }
    shots.each_with_index do |(subject, png), index|
      rgb, (width, height) = rgba_png_to_rgb(png)
      path = output / "#{index + 1}_en-US.png"
      path.open("wbx") { |file| file.write(rgb) }
      record["files"] << { "file" => path.basename.to_s, "subject" => subject, "size" => "#{width}x#{height}",
                           "sha256" => Digest::SHA256.hexdigest(rgb) }
    end
    puts JSON.pretty_generate(record)
  end
end

StoreScreenshots.main(ARGV) if $PROGRAM_NAME == __FILE__
