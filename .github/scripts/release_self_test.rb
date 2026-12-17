# frozen_string_literal: true

require "digest"
require "fileutils"
require "json"
require "open3"
require "stringio"
require "tmpdir"
require "zlib"

# Exercise the release tools offline. Only the bundletool reader is replaced.
module ReleaseSelfTest
  FIXTURES = File.join(__dir__, "fixtures", "assert_play_bundle")
  VERSIONS = "gradle/libs.versions.toml"

  class Checks
    def initialize
      @failures = []
      @count = 0
    end

    def capture
      previous = $stdout
      output = StringIO.new
      $stdout = output
      [yield, output.string]
    ensure
      $stdout = previous
    end

    def check(name, passed, detail, diagnostics = "")
      @count += 1
      puts "  #{(passed ? 'ok' : 'MISMATCH').ljust(8)} #{name}: #{detail}"
      return if passed

      @failures << name
      puts diagnostics unless diagnostics.empty?
    end

    def outcome(name, expected, *evidence, &block)
      actual, output = capture(&block)
      missing = evidence.reject { |text| output.include?(text) }
      detail = "exit #{actual}, expected #{expected}"
      detail += ", missing #{missing.inspect}" unless missing.empty?
      check(name, actual == expected && missing.empty?, detail, output)
    end

    def finish(summary, expected:)
      raise "Ran #{@count} checks, expected #{expected}" unless @count == expected

      if @failures.empty?
        puts "self-test PASS: #{summary}"
        0
      else
        puts "self-test FAIL: #{@failures.size} of #{@count} mismatched: #{@failures.inspect}"
        1
      end
    end
  end

  def self.release_pr_guard(api)
    pinned = "4" * 40
    moved = "5" * 40
    statuses = %w[BEHIND BLOCKED CLEAN DIRTY DRAFT HAS_HOOKS UNKNOWN UNSTABLE]
    # Keep expected outcomes independent of the production lists of passing states.
    cases = {
      "MERGEABLE"   => [1, 1, 0, 1, 1, 0, 3, 0],
      "CONFLICTING" => [1, 1, 1, 1, 1, 1, 3, 1],
      "UNKNOWN"     => [3, 3, 3, 3, 3, 3, 3, 3]
    }.flat_map do |mergeable, codes|
      statuses.zip(codes).map { |status, code| [mergeable, status, pinned, code] }
    end
    cases << ["MERGEABLE", "CLEAN", moved, 1]
    evidence = { 0 => "DECISION PASS", 1 => "DECISION FAIL: the release PR cannot merge", 3 => "DECISION RETRY" }
    raise "Missing PR decision" unless cases.map(&:last).uniq.sort == [0, 1, 3]

    checks = Checks.new
    Dir.mktmpdir do |dir|
      file = File.join(dir, "pr.json")
      cases.each_with_index do |(mergeable, status, head, expected), index|
        File.write(file, JSON.generate(number: index + 1, mergeable: mergeable, mergeStateStatus: status, headRefOid: head))
        label = "#{mergeable} / #{status}" + (head == pinned ? "" : ", head moved")
        checks.outcome(label, expected, evidence.fetch(expected)) { api.run(file, pinned) }
      end
    end
    checks.finish("25 fixtures, PASS, RETRY and FAIL each shown", expected: 25)
  end

  def self.release_bump_guard(api)
    parent = "1" * 40
    other = "2" * 40
    variant = lambda do |verified: true, reason: "valid", parents: [parent], files: [[VERSIONS, "modified"]]|
      {
        sha: "3" * 40,
        commit: { message: "chore: bump to v.1.54.0 (code 58)", verification: { verified: verified, reason: reason } },
        parents: parents.map { |sha| { sha: sha } },
        files: files.map { |name, state| { filename: name, status: state } }
      }
    end
    cases = [
      ["verified, one parent, one modified TOML", variant.call, 0, "DECISION PASS"],
      ["unverified (M-R1)", variant.call(verified: false, reason: "unsigned"), 1,
       "DECISION FAIL: commit.verification.verified is false, not true (verification.reason=unsigned)"],
      ["gpgverify_unavailable (M-R4)", variant.call(verified: false, reason: "gpgverify_unavailable"), 3, "DECISION RETRY"],
      ["gpgverify_error (M-R4)", variant.call(verified: false, reason: "gpgverify_error"), 3, "DECISION RETRY"],
      ["two parents", variant.call(parents: [parent, other]), 1, "DECISION FAIL: parents are"],
      ["another parent (M-R2)", variant.call(parents: [other]), 1, "DECISION FAIL: parents are"],
      ["two files (M-R3)", variant.call(files: [[VERSIONS, "modified"], ["README.md", "modified"]]), 1,
       "DECISION FAIL: files are"],
      ["another file", variant.call(files: [["README.md", "modified"]]), 1, "DECISION FAIL: files are"],
      ["status added", variant.call(files: [[VERSIONS, "added"]]), 1, "DECISION FAIL: files are"]
    ]
    checks = Checks.new
    Dir.mktmpdir do |dir|
      file = File.join(dir, "commit.json")
      cases.each do |name, commit, expected, evidence|
        File.write(file, JSON.generate(commit))
        checks.outcome(name, expected, evidence) { api.run(file, parent, VERSIONS) }
      end
    end
    checks.finish("9 fixtures, PASS, RETRY and FAIL each shown", expected: 9)
  end

  def self.wear_track_decision(api, fixtures: FIXTURES)
    toml = File.join(fixtures, "versions.toml")
    internal = "wear:internal"
    track = lambda do |id, *codes|
      releases = codes.empty? ? [] : [{ status: "completed", versionCodes: codes }]
      { id: id, releases: releases }
    end
    production = track.call("production", 52)
    empty = track.call(internal)
    cases = [
      ["missing configured track (M-B1)", internal, [production, track.call("wear:qa")], "absent", nil, 1,
       "DECISION FAIL: configured track 'wear:internal' does not exist: it is not among the 2 Play tracks " \
       "['production', 'wear:qa']"],
      ["code present (M-B2)", internal, [production, track.call(internal, 1_000_052)], "listed", [1_000_052], 0,
       "DECISION SKIP"],
      ["code absent (M-B3)", internal, [production, track.call(internal, 1_000_051)], "listed", [1_000_051], 0,
       "expected versionCode 1000052; on wear:internal", "DECISION UPLOAD"],
      ["empty track list (M-B4)", internal, [], "empty", [], 1, "DECISION FAIL: Play returned no tracks"],
      ["trackEmpty", internal, [production], "empty", [], 0, "edits.tracks.get answers trackEmpty", "DECISION UPLOAD"],
      ["found with code", internal, [production], "found", [1_000_052], 0,
       "edits.tracks.get returns it", "DECISION SKIP"],
      ["found without code", internal, [production], "found", [1_000_051], 0,
       "edits.tracks.get returns it", "DECISION UPLOAD"],
      ["found without read codes", internal, [production], "found", nil, 2, "no version codes were read for the found track"],
      ["listed without releases", internal, [empty], "listed", [], 0, "DECISION UPLOAD"],
      ["code on other track", internal, [empty, track.call("wear:production", 1_000_052)], "listed", [], 0,
       "WARNING: versionCode 1000052 is already on ['wear:production']", "DECISION UPLOAD"],
      ["unknown probe", internal, [production], "error", nil, 2, "is not listed and its probe is 'error'"],
      ["inconsistent probe", internal, [empty], "absent", nil, 2, "is listed, but the reader recorded probe 'absent'"],
      ["listed without read codes", internal, [empty], "listed", nil, 2, "no version codes were read"],
      ["phone production", "production", [production], "listed", [52], 1,
       "DECISION FAIL: track id 'production' is not a Wear track"],
      ["phone internal", "internal", [production, track.call("internal")], "listed", [], 1,
       "DECISION FAIL: track id 'internal' is not a Wear track"],
      ["public production", "wear:production", [production, track.call("wear:production")], "listed", [], 1,
       "DECISION FAIL: track id 'wear:production' is a public Wear track"],
      ["public beta", "wear:beta", [production, track.call("wear:beta")], "listed", [], 1,
       "DECISION FAIL: track id 'wear:beta' is a public Wear track"],
      ["closed owner track", "wear:owner-test", [production, track.call("wear:owner-test")], "listed", [], 0,
       "expected versionCode 1000052; on wear:owner-test", "DECISION UPLOAD"]
    ]
    states = cases.map do |name, selected, tracks, probe, codes, expected, *evidence|
      state = { tracks: tracks, configuredTrack: selected, configuredTrackProbe: probe, configuredTrackVersionCodes: codes }
      [name, selected, state, expected, *evidence]
    end
    states << ["wrong track", internal, { tracks: [], configuredTrack: "wear:qa", configuredTrackVersionCodes: nil },
               2, "read for track 'wear:qa', not 'wear:internal'"]
    states << ["missing tracks", internal, { configuredTrack: internal }, 2, "state has no 'tracks' list"]
    checks = Checks.new
    Dir.mktmpdir do |dir|
      file = File.join(dir, "state.json")
      states.each do |name, selected, state, expected, *evidence|
        File.write(file, JSON.generate(state))
        checks.outcome(name, expected, *evidence) { api.run(file, selected, toml) }
      end
    end
    checks.finish("20 cases, FAIL, SKIP, UPLOAD and exit 2 each shown", expected: 20)
  end

  def self.png(width, height, type: 2, extra: {}, bad_crc: false)
    chunk = lambda do |name, bytes|
      crc = Zlib.crc32(name + bytes)
      crc ^= 1 if bad_crc && name == "IHDR"
      [bytes.bytesize].pack("N") + name + bytes + [crc].pack("N")
    end
    channels = { 2 => 3, 3 => 1, 6 => 4 }.fetch(type)
    pixels = "\0".b * ((1 + width * channels) * height)
    "\x89PNG\r\n\x1A\n".b +
      chunk.call("IHDR", [width, height, 8, type, 0, 0, 0].pack("N2C5")) +
      extra.map { |name, bytes| chunk.call(name, bytes) }.join +
      chunk.call("IDAT", Zlib.deflate(pixels)) + chunk.call("IEND", "".b)
  end

  def self.assert_store_screenshots(api)
    first = "1_en-US.png"
    large = png(480, 480)
    minimum = png(384, 384)
    cases = [
      ["RGB 480 and 384", { first => large, "2_en-US.png" => large, "3_en-US.png" => minimum }, 0, "RESULT PASS (3/3"],
      ["383x383 (M-B5)", { first => png(383, 383) }, 1, "smaller than 384 px: 383x383"],
      ["non-square (M-B6)", { first => png(480, 400) }, 1, "not square: 480x400"],
      ["RGBA (M-B7)", { first => png(480, 480, type: 6) }, 1, "colour type 6 (RGBA)"],
      ["empty (M-B8)", {}, 1, "RESULT FAIL: zero screenshots"],
      ["RGB with tRNS", { first => png(480, 480, extra: { "tRNS" => "\0".b * 6 }) }, 1, "tRNS chunk present"],
      ["palette", { first => png(480, 480, type: 3, extra: { "PLTE" => "\0".b * 3 }) }, 1, "colour type 3 (palette)"],
      ["corrupt IHDR CRC", { first => png(480, 480, bad_crc: true) }, 1, "bad CRC in IHDR"],
      ["JPEG named PNG", { first => "\xFF\xD8\xFF\xE0".b + "\0".b * 64 }, 1, "bad signature"],
      ["numbering gap", { first => large, "3_en-US.png" => large }, 1, "name '3_en-US.png', expected 2_en-US.png"],
      ["wrong language", { "1_ru-RU.png" => large }, 1, "expected 1_en-US.png"],
      ["lexical order", (1..10).to_h { |n| ["#{n}_en-US.png", minimum] }, 1, "name '10_en-US.png', expected 1_en-US.png"]
    ]
    checks = Checks.new
    cases.each do |name, files, expected, evidence|
      Dir.mktmpdir do |dir|
        directory = File.join(dir, "en-US", "images", "wearScreenshots")
        FileUtils.mkdir_p(directory)
        files.each { |file, bytes| File.binwrite(File.join(directory, file), bytes) }
        checks.outcome(name, expected, evidence) { api.check_directory(directory) }
      end
    end
    checks.finish("12 cases", expected: 12)
  end

  class FixtureReader
    def initialize(spec, dumps, fixtures)
      file = spec.fetch("manifest")
      xml = File.read(File.join(fixtures, file), encoding: "UTF-8")
      @manifest = replace_once(xml, spec.fetch("replace", []), spec.fetch("name"))
      bundle = spec.fetch("resources", file.split(".").first)
      @resources = dumps.fetch(bundle).transform_values { |lines| lines.join("\n") }
      spec.fetch("resource_replace", {}).each do |name, pairs|
        @resources[name] = replace_once(@resources.fetch(name), pairs, "#{spec.fetch('name')}: #{name}")
      end
      spec.fetch("resource_absent", []).each do |name|
        @resources.delete(name) { raise "#{spec.fetch('name')}: no such resource #{name}" }
      end
    end

    def manifest(_aab)
      @manifest
    end

    def resource(_aab, name)
      @resources.fetch(name, "")
    end

    private

    def replace_once(text, pairs, label)
      pairs.reduce(text) do |value, (old, replacement)|
        matches = value.scan(old).size
        raise "#{label}: replacement anchor matched #{matches} times" unless matches == 1

        # Substitute literal bytes, including any backslashes in a resource dump.
        value.sub(old) { replacement }
      end
    end
  end

  def self.build_fixture_bundle(dir, spec, fixtures)
    shape = spec.fetch("bundle", "zip")
    return File.join(dir, "absent.aab") if shape == "missing"

    archive = File.join(dir, shape == "empty" ? "empty.aab" : "bundle.aab")
    if shape == "empty"
      File.binwrite(archive, "")
      return archive
    end

    files = { "base/manifest/AndroidManifest.xml" => "fixture" }
    spec.fetch("resource_tables", ["base/resources.pb"]).each { |name| files[name] = "fixture" }
    icon = spec.fetch("anydpi_xml", "ic_launcher.adaptive.pb")
    files["base/res/mipmap-anydpi-v26/ic_launcher.xml"] = File.binread(File.join(fixtures, icon)) if icon
    spec.fetch("entries", []).each { |name| files[name] = "\x7FELF".b }
    files.each do |name, bytes|
      raise "Unsafe fixture entry #{name}" if name.start_with?("/", "-") || name.split("/").include?("..")

      path = File.join(dir, name)
      FileUtils.mkdir_p(File.dirname(path))
      File.binwrite(path, bytes)
    end
    log, status = Open3.capture2e({ "ZIPOPT" => nil }, "zip", "-q", "-X", archive, *files.keys, chdir: dir)
    raise "Cannot create fixture bundle: #{log}" unless status.success?
    return archive unless shape == "two"

    FileUtils.cp(archive, File.join(dir, "other.aab"))
    File.join(dir, "*.aab")
  end

  def self.assert_play_bundle(api, fixtures: FIXTURES)
    cases = JSON.parse(File.read(File.join(fixtures, "cases.json")))
    dumps = JSON.parse(File.read(File.join(fixtures, "resources.json")))
    checks = Checks.new
    seen = (1..12).to_h { |number| ["G#{number}", []] }
    errors = 0
    cases.each do |spec|
      name = spec.fetch("name")
      reader = FixtureReader.new(spec, dumps, fixtures)
      toml = File.join(fixtures, spec.fetch("toml"))
      results, log = checks.capture do
        Dir.mktmpdir do |dir|
          pattern = build_fixture_bundle(dir, spec, fixtures)
          api.evaluate(pattern, spec.fetch("role"), toml, reader)
        rescue api::GateError => e
          e
        end
      end
      if spec.key?("gate_error")
        errors += 1
        expected = spec.fetch("gate_error")
        actual = results.is_a?(api::GateError) ? results.message : nil
        checks.check(name, actual && actual.include?(expected), "GATE ERROR #{actual.inspect}, expected #{expected.inspect}", log)
      elsif results.is_a?(api::GateError)
        checks.check(name, false, "unexpected GATE ERROR #{results.message}", log)
      else
        expected = seen.keys.to_h { |gate| [gate, "PASS"] }.merge(spec.fetch("expect"))
        actual = results.transform_values(&:first)
        actual.each { |gate, status| seen.fetch(gate) << status }
        detail = actual.map { |gate, status| "#{gate}=#{status}" }.join(" ")
        checks.check(name, actual == expected, detail, "#{log}expected #{expected.inspect}\n#{results.inspect}")
      end
    end
    missing = seen.select { |_, results| !(%w[PASS FAIL] - results).empty? }.keys
    unless missing.empty?
      puts "self-test FAIL: no case shows both PASS and FAIL for #{missing.join(', ')}"
      return 1
    end
    checks.finish("#{cases.size} cases (#{errors} expecting a gate error), every check shown both PASS and FAIL",
                  expected: cases.size)
  end

  class ListingCases
    PHONE = "fastlane/metadata/android/en-US"
    SHOTS = "#{PHONE}/images/phoneScreenshots"
    WEAR = "fastlane/metadata-wear/android/en-US/images/wearScreenshots"
    BASE = "[versions]\nversionName = \"1.0.0\"\n"
    CURRENT = "[versions]\nversionName = \"1.1.0\"\n"

    def initialize(api)
      @api = api
      @checks = Checks.new
    end

    def run
      with_repository do
        set_up_releases
        compare_listings
        compare_working_tree
      end
      with_repository { adopt_round_trip("emptied", []) }
      with_repository { adopt_round_trip("reordered", %w[shot-b shot-a]) }
      with_repository { compare_mixed_case_files }
      @checks.finish("20 checks, OK, DRIFT, override and FAIL each shown", expected: 20)
    end

    private

    def with_repository
      Dir.mktmpdir do |dir|
        @repo = dir
        git("init", "-q")
        yield
      end
    end

    def git(*args)
      # No inherited index, signing, hooks or repository when creating the disposable history.
      env = { "PATH" => ENV.fetch("PATH"), "HOME" => @repo, "GIT_CONFIG_NOSYSTEM" => "1" }
      output, status = Open3.capture2e(env, "git", "-C", @repo, *args, unsetenv_others: true)
      raise "Fixture git #{args.first} failed: #{output}" unless status.success?
    end

    def write(path, bytes)
      FileUtils.mkdir_p(File.dirname(path))
      File.binwrite(path, bytes)
    end

    def commit(message, files, tag: nil)
      files.each do |name, bytes|
        path = File.join(@repo, name)
        bytes.nil? ? File.unlink(path) : write(path, bytes)
      end
      git("add", "-A", "--", "gradle", "fastlane")
      git("-c", "user.name=self-test", "-c", "user.email=self-test@invalid",
          "commit", "-q", "--allow-empty", "-m", message)
      git("tag", tag) if tag
    end

    def set_up_releases
      commit("base", {
        VERSIONS => BASE,
        "#{PHONE}/title.txt" => "Workeeper\n",
        "#{PHONE}/video.txt" => "",
        "#{PHONE}/images/icon.png" => "icon",
        "#{SHOTS}/1_en-US.png" => "shot-a",
        "#{SHOTS}/2_en-US.png" => "shot-b",
        "#{PHONE}/changelogs/1.txt" => "ignored\n"
      }, tag: "release-v.1.0.0")
      commit("deployed", {
        VERSIONS => CURRENT,
        "#{PHONE}/title.txt" => "Workeeper: gym log\n",
        "#{WEAR}/1_en-US.png" => "shot-a",
        "#{WEAR}/2_en-US.png" => "shot-b"
      }, tag: "release-v.1.1.0")
    end

    def remote(text = {}, images = {})
      encoded = images.transform_values do |entries|
        entries.map do |bytes|
          { "id" => "1", "url" => "https://example.invalid/i", "sha256" => Digest::SHA256.hexdigest(bytes) }
        end
      end
      { "languages" => { "en-US" => { "text" => text, "images" => encoded } } }
    end

    def output(label)
      File.join(@repo, "out", label)
    end

    def decide(label, role, remote_state, allow = false)
      plan, = @api.plan(@repo, role)
      @api.decide(@repo, role, plan, remote_state, output(label), allow)
    rescue @api::DriftError => e
      puts "LISTING ERROR (exit 2): #{e.message}"
      2
    end

    def compare_listings
      texts = { "title" => "Workeeper", "video" => "" }
      images = { "icon" => ["icon"], "phoneScreenshots" => %w[shot-a shot-b] }
      @base_remote = remote(texts, images)
      edit = "Workeeper (Console edit)"
      console = remote(texts.merge("title" => edit), images)
      cases = [
        ["remote differs from both (M-C1)", "phone", console, false, 1, "DRIFT en-US/text/title"],
        ["remote equals base (M-C2)", "phone", @base_remote, false, 0,
         "OK    en-US/text/title: OK (remote == base, repository change)"],
        ["remote equals local (M-C3)", "phone", remote(texts.merge("title" => "Workeeper: gym log"), images), false, 0,
         "OK    en-US/text/title: OK (remote == local)"],
        ["screenshots reordered (M-C4)", "phone", remote(texts, images.merge("phoneScreenshots" => %w[shot-b shot-a])),
         false, 1, "DRIFT en-US/screenshots/phoneScreenshots"],
        ["override (M-C5)", "phone", console, true, 0, "WARNING: listing DRIFT overridden"],
        ["CRLF and trailing whitespace", "phone", remote(texts.merge("title" => "Workeeper \u00a0\r\n\u2003\r\n\u00a0"), images),
         false, 0, "RESULT OK: 4 items"],
        ["exclude deployed tag", "phone", @base_remote, false, 0, "base release-v.1.0.0, excluding release-v.1.1.0"],
        ["no Wear images at base or remote", "wear", remote({}, "wearScreenshots" => []), false, 0,
         "OK (remote == base, repository change)"],
        ["Wear images differ from both", "wear", remote({}, "wearScreenshots" => ["console"]), false, 1,
         "DRIFT en-US/screenshots/wearScreenshots"],
        ["missing remote field", "phone", remote({ "title" => "Workeeper" }, images), false, 2,
         "remote state has no en-US text field video"]
      ]
      cases.each_with_index do |(name, role, state, allow, expected, evidence), index|
        @checks.outcome(name, expected, evidence) { decide(index.to_s, role, state, allow) }
      end
      title = File.join(output("0"), PHONE, "title.txt")
      @checks.check("remote title artifact (M-C1)", File.file?(title) && File.binread(title) == edit, "#{PHONE}/title.txt")
    end

    def compare_working_tree
      title = File.join(@repo, PHONE, "title.txt")
      original = File.binread(title)
      File.binwrite(title, "edited after checkout\n")
      @checks.outcome("dirty compared file", 2, "working tree differs") { decide("dirty", "phone", @base_remote) }
      File.binwrite(title, original)
      [
        ["new screenshot", "#{SHOTS}/3_en-US.png", 2],
        ["new language", "fastlane/metadata/android/de-DE/title.txt", 2],
        ["hidden file", "#{SHOTS}/.DS_Store", 0],
        ["notes", "#{PHONE}/notes.md", 0]
      ].each do |label, name, expected|
        path = File.join(@repo, name)
        write(path, "new")
        evidence = expected.zero? ? "RESULT OK" : "the working tree would upload"
        @checks.outcome(label, expected, evidence) { decide(label, "phone", @base_remote) }
        File.unlink(path)
      end
      commit("no wear metadata", { "#{WEAR}/1_en-US.png" => nil, "#{WEAR}/2_en-US.png" => nil })
      @checks.outcome("zero compared items (M-C6)", 2, "zero compared items") { decide("zero", "wear", remote) }
    end

    def adopt_round_trip(label, shots)
      commit("base", { VERSIONS => BASE, "#{PHONE}/title.txt" => "T\n",
                       "#{SHOTS}/1_en-US.png" => "shot-a", "#{SHOTS}/2_en-US.png" => "shot-b" },
             tag: "release-v.1.0.0")
      commit("deployed", { VERSIONS => CURRENT })
      state = remote({ "title" => "T" }, "phoneScreenshots" => shots)
      first, log = @checks.capture { decide("first", "phone", state) }
      name = "adopt #{label} screenshots"
      unless first == 1
        @checks.check(name, false, "expected DRIFT before adoption, got #{first}", log)
        return
      end

      out = output("first")
      fetch = JSON.parse(File.read(File.join(out, "fetch.json")))
      raise "Unexpected image count" unless fetch.size == shots.size

      by_sha = %w[shot-a shot-b].to_h { |bytes| [Digest::SHA256.hexdigest(bytes), bytes] }
      fetch.each_with_index do |item, index|
        path = item.fetch("path")
        raise "Unexpected image path #{path}" unless path == "#{SHOTS}/#{index + 1}_en-US"

        write(File.join(out, "#{path}.png"), by_sha.fetch(item.fetch("sha256")))
      end
      adopted, = @checks.capture { @api.adopt(@repo, out) }
      commit("adopt Play's listing", {})
      second, log = @checks.capture { decide("second", "phone", state) }
      actual = Dir.glob(File.join(@repo, SHOTS, "*")).sort.map { |path| File.binread(path) }
      @checks.check(name, adopted == 0 && second == 0 && actual == shots,
                    "exit #{first} before, #{second} after, images #{actual.inspect}", log)
    end

    def compare_mixed_case_files
      commit("deployed", { VERSIONS => CURRENT, "#{PHONE}/title.txt" => "T\n",
                           "#{PHONE}/images/Icon.PNG" => "icon", "#{PHONE}/images/PhoneScreenshots/1_en-US.png" => "shot" })
      state = remote({ "title" => "T" }, "icon" => ["icon"], "phoneScreenshots" => ["shot"])
      @checks.outcome("case-variant names", 0, "en-US/image/icon", "en-US/screenshots/phoneScreenshots") do
        decide("mixed", "phone", state)
      end
    end
  end

  def self.listing_drift(api)
    ListingCases.new(api).run
  end
end
