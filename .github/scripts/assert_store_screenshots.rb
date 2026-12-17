# frozen_string_literal: true

require "zlib"

module AssertStoreScreenshots
  extend self
  COLORS = { 0 => "grey", 2 => "RGB", 3 => "palette", 4 => "grey+alpha", 6 => "RGBA" }.freeze

  def read_png_header(path)
    File.open(path, "rb") do |io|
      raise "bad signature" unless io.read(8) == "\x89PNG\r\n\x1A\n".b
      names = []
      header = nil
      until io.eof?
        chunk = io.read(8)
        raise "truncated chunk" unless chunk.bytesize == 8
        length, name = chunk.unpack("Na4")
        raise "truncated #{name} chunk" if io.size - io.pos < length + 4
        data = io.read(length)
        raise "bad CRC in #{name} chunk" unless io.read(4).unpack1("N") == Zlib.crc32(name + data)
        raise "first chunk is not IHDR" if names.empty? && name != "IHDR"
        if name == "IHDR"
          raise "invalid IHDR" unless length == 13 && !header
          header = data.unpack("N2C2")
        end
        return [*header, names] if name == "IDAT"
        names << name
      end
      raise "missing image data"
    end
  end

  def check_file(path, index, language)
    failures = []
    expected = "#{index}_#{language}.png"
    name = File.basename(path)
    failures << "name '#{name}', expected #{expected}" unless name == expected
    width, height, depth, type, chunks = read_png_header(path)
    size = "#{width}x#{height}"
    color = "colour type #{type} (#{COLORS[type]})"
    failures << "#{color}, expected 2 (RGB without alpha)" unless type == 2
    failures << "tRNS chunk present" if chunks.include?("tRNS")
    failures << "not square: #{size}" unless width == height
    failures << "smaller than 384 px: #{size}" if [width, height].min < 384
    [failures, "#{size} #{color} #{depth}-bit"]
  rescue RuntimeError, SystemCallError => e
    [failures + [e.message], "unreadable"]
  end

  def check_directory(dir)
    language = File.basename(File.dirname(File.dirname(dir)))
    files = Dir.children(dir).reject { |entry| entry.start_with?(".") }.sort
    if files.empty?
      puts "RESULT FAIL: zero screenshots"
      return 1
    end
    passed = files.each_with_index.count do |name, index|
      failures, description = check_file(File.join(dir, name), index + 1, language)
      puts "  #{failures.empty? ? 'PASS' : 'FAIL'} #{name}: #{description} #{failures.join(', ')}"
      failures.empty?
    end
    puts "RESULT #{passed == files.size ? 'PASS' : 'FAIL'} (#{passed}/#{files.size} files pass)"
    passed == files.size ? 0 : 1
  rescue SystemCallError => e
    puts "FAIL #{e.message}"
    1
  end
end

if $PROGRAM_NAME == __FILE__
  if ARGV == ["--self-test"]
    require_relative "release_self_test"
    exit ReleaseSelfTest.assert_store_screenshots(AssertStoreScreenshots)
  end
  exit 2 unless ARGV.length == 1
  exit AssertStoreScreenshots.check_directory(ARGV.first)
end
