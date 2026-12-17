# frozen_string_literal: true

require_relative "assert_play_bundle"

module WearTrackDecision
  extend self

  def decide(state, track, code)
    return ["FAIL", "track id '#{track}' is not a Wear track"] unless track.start_with?("wear:")
    return ["FAIL", "track id '#{track}' is a public Wear track"] if %w[wear:production wear:beta].include?(track)
    raise ArgumentError, "state has no 'tracks' list" unless state.is_a?(Hash) && state["tracks"].is_a?(Array)
    actual = state["configuredTrack"]
    raise ArgumentError, "state was read for track '#{actual}', not '#{track}'" unless actual == track
    tracks = state["tracks"]
    puts "Play returned #{tracks.size} tracks:"
    return ["FAIL", "Play returned no tracks"] if tracks.empty?
    elsewhere = []
    ids = tracks.map do |entry|
      codes = entry.fetch("releases", []).flat_map { |release| release.fetch("versionCodes", []) }.uniq.sort
      id = entry.fetch("id")
      puts "  #{id}: version codes #{codes.inspect}"
      elsewhere << id if id != track && codes.include?(code)
      id
    end
    probe = state["configuredTrackProbe"]
    codes = state["configuredTrackVersionCodes"]
    if ids.include?(track)
      raise ArgumentError, "track '#{track}' is listed, but the reader recorded probe '#{probe}'" unless probe == "listed"
    elsif probe == "absent"
      return ["FAIL", "configured track '#{track}' does not exist: it is not among the #{ids.size} Play tracks " \
                      "['#{ids.join("', '")}']. Correct WEAR_TRACK or dispatch with wear_track"]
    elsif probe == "empty"
      puts "configured track '#{track}' is not listed, edits.tracks.get answers trackEmpty"
      codes = []
    elsif probe == "found"
      puts "configured track '#{track}' is not listed, edits.tracks.get returns it"
    else
      raise ArgumentError, "configured track '#{track}' is not listed and its probe is '#{probe}'"
    end
    raise ArgumentError, "no version codes were read for the #{probe} track '#{track}'" unless codes.is_a?(Array)
    puts "expected versionCode #{code}; on #{track}: #{codes.sort.inspect}"
    return ["SKIP", "versionCode #{code} is already on #{track}"] if codes.include?(code)
    puts "WARNING: versionCode #{code} is already on ['#{elsewhere.join("', '")}']" if elsewhere.any?
    ["UPLOAD", "versionCode #{code} is not on #{track}"]
  end

  def run(file, track, toml)
    code, = AssertPlayBundle.expected_identity("wear", *AssertPlayBundle.read_toml_identity(toml))
    decision, reason = decide(JSON.parse(File.read(file)), track, code)
    if decision == "FAIL"
      puts "DECISION FAIL: #{reason}"
      return 1
    end
    puts "reason: #{reason}", "DECISION #{decision}"
    0
  rescue SystemCallError, JSON::ParserError, KeyError, TypeError, ArgumentError, AssertPlayBundle::GateError => e
    puts "DECISION ERROR (exit 2): #{e.message}"
    2
  end

  def main(argv)
    toml = "#{AssertPlayBundle::ROOT}/gradle/libs.versions.toml"
    state = track = nil
    OptionParser.new do |opts|
      opts.on("--state FILE") { |s| state = s }
      opts.on("--track ID") { |s| track = s }
      opts.on("--toml FILE") { |s| toml = s }
      opts.on("--self-test") do
        require_relative "release_self_test"
        return ReleaseSelfTest.wear_track_decision(self)
      end
    end.parse!(argv)
    raise OptionParser::MissingArgument, "--state and --track" unless state && track && argv.empty?
    run(state, track, toml)
  rescue OptionParser::ParseError => e
    warn e.message
    2
  end
end

exit WearTrackDecision.main(ARGV) if $PROGRAM_NAME == __FILE__
