# frozen_string_literal: true

require "digest"
require "fileutils"
require "json"
require "open3"
require "optparse"
require "tmpdir"
require_relative "version_catalog"

module ListingDrift
  extend self
  class DriftError < StandardError; end

  ROOT = File.expand_path("../..", __dir__)
  ROLES = { "phone" => "fastlane/metadata/android", "wear" => "fastlane/metadata-wear/android" }.freeze
  SHOTS = %w[phoneScreenshots sevenInchScreenshots tenInchScreenshots tvScreenshots wearScreenshots].freeze
  EXTENSIONS = %w[png jpg jpeg].freeze

  def git(repo, *args)
    env = ENV.keys.grep(/\AGIT_(?:DIR|WORK_TREE|INDEX_FILE|COMMON_DIR)\z/).to_h { |key| [key, nil] }
    out, err, status = Open3.capture3(env, "git", "-C", repo, *args, binmode: true)
    raise DriftError, err unless status.success?
    out
  end

  def tree(repo, ref, root)
    git(repo, "ls-tree", "-r", "-z", "--name-only", ref, "--", root)
      .split("\0").map { |file| file.delete_prefix("#{root}/") }
  end

  # Match supply's image extension precedence and lexical screenshot order.
  def compared_items(paths, role)
    items = {}
    paths.reject { |p| p.split("/").any? { |part| part.start_with?(".") } }
         .group_by { |p| p.split("/").first }.sort.each do |language, files|
      if role == "phone"
        %w[title short_description full_description video].each do |field|
          path = "#{language}/#{field}.txt"
          items["#{language}/text/#{field}"] = [path] if files.include?(path)
        end
        %w[featureGraphic icon tvBanner].each do |kind|
          found = EXTENSIONS.flat_map { |ext| files.select { |p| p.casecmp?("#{language}/images/#{kind}.#{ext}") } }
          items["#{language}/image/#{kind}"] = [found.last] if found.any?
        end
      end
      SHOTS.each do |kind|
        found = files.select do |file|
          File.dirname(file).casecmp?("#{language}/images/#{kind}") && EXTENSIONS.include?(File.extname(file).delete_prefix(".").downcase)
        end
        items["#{language}/screenshots/#{kind}"] = found.sort if found.any?
      end
    end
    items
  end

  def normalize(text)
    text.to_s.gsub("\r\n", "\n").split("\n").map { |line| line.sub(/[[:space:]\u001c-\u001f]+\z/, "") }.join("\n").sub(/\n+\z/, "")
  end

  def item_value(repo, ref, root, kind, files)
    return kind == "text" ? "" : [] if ref.nil? || files.empty?
    data = files.map { |path| git(repo, "show", "#{ref}:#{root}/#{path}") }
    return normalize(data.first.force_encoding("UTF-8")) if kind == "text"
    data.map { |bytes| Digest::SHA256.hexdigest(bytes) }
  end

  def remote_value(remote, language, kind, name)
    entry = remote.dig("languages", language)
    raise DriftError, "remote state has no language #{language}" unless entry
    if kind == "text"
      raise DriftError, "remote state has no #{language} text field #{name}" unless entry.fetch("text", {}).key?(name)
      return normalize(entry["text"][name])
    end
    images = entry.dig("images", name)
    raise DriftError, "remote state has no #{language} image type #{name}" unless images.is_a?(Array)
    images.map { |image| image.fetch("sha256") }
  end

  def plan(repo, role, ref = "HEAD")
    root = ROLES.fetch(role)
    items = compared_items(tree(repo, ref, root), role)
    languages = {}
    items.each_key do |key|
      language, kind, name = key.split("/")
      entry = languages[language] ||= { "text" => [], "images" => [] }
      entry[kind == "text" ? "text" : "images"] << name
    end
    [{ "role" => role, "root" => root, "ref" => git(repo, "rev-parse", ref).strip, "languages" => languages }, items]
  end

  def assert_clean(repo, root, role, items)
    base = File.join(repo, root)
    files = Dir.glob("**/*", base: base).select { |file| File.file?(File.join(base, file)) }
    raise DriftError, "the working tree would upload different files" unless compared_items(files, role) == items
    paths = items.values.flatten.map { |file| "#{root}/#{file}" }
    dirty = git(repo, "status", "--porcelain", "--", *paths)
    raise DriftError, "the working tree differs from the deployed commit:\n#{dirty}" unless dirty.empty?
  end

  def decide(repo, role, planned, remote, out, allow, ref = "HEAD")
    expected, items = plan(repo, role, ref)
    root = expected["root"]
    raise DriftError, "the plan does not match the deployed commit" unless planned == expected
    raise DriftError, "zero compared items under #{root}" if items.empty?
    assert_clean(repo, root, role, items)
    version = VersionCatalog.parse(git(repo, "show", "#{ref}:gradle/libs.versions.toml"), "versionName").first
    current = "release-v.#{version}"
    tags = git(repo, "tag", "--merged", ref, "--list", "release-v.*").split.grep(/\Arelease-v\.\d+\.\d+\.\d+\z/)
    base = (tags - [current]).max_by { |tag| tag.scan(/\d+/).map(&:to_i) }
    previous = base ? compared_items(tree(repo, base, root), role) : {}
    puts "#{role} listing: #{items.size} items, base #{base || '(none)'}, excluding #{current}, local #{expected['ref'][0, 12]}"
    drifted = {}
    verdicts = items.map do |key, files|
      language, kind, name = key.split("/")
      old = item_value(repo, base, root, kind, previous.fetch(key, []))
      local = item_value(repo, ref, root, kind, files)
      value = remote_value(remote, language, kind, name)
      verdict = if value == old
                  local == old ? "OK (remote == base == local)" : "OK (remote == base, repository change)"
                elsif value == local
                  "OK (remote == local)"
                else
                  drifted[key] = [files, old, local, value]
                  "DRIFT"
                end
      status = verdict.split.first
      puts format("  %-5s %s: %s", status, key, verdict)
      { "item" => key, "verdict" => status }
    end
    if drifted.empty?
      puts "RESULT OK: #{items.size} items, no drift"
      return 0
    end
    write_artifact(out, root, remote, drifted, verdicts)
    message = allow ? "WARNING: listing DRIFT overridden by allow_listing_overwrite" : "RESULT DRIFT"
    puts "#{message}: #{drifted.size} of #{items.size} items differ from both base and local. See #{out}"
    allow ? 0 : 1
  end

  def write(path, content)
    FileUtils.mkdir_p(File.dirname(path))
    File.write(path, content)
  end

  def write_artifact(out, root, remote, drifted, verdicts)
    fetch = []
    delete = []
    drifted.each do |key, (files, old, local, value)|
      puts "--- DRIFT #{key}"
      language, kind, name = key.split("/")
      if kind == "text"
        write("#{out}/#{root}/#{language}/#{name}.txt", remote.dig("languages", language, "text", name).to_s)
        Dir.mktmpdir do |dir|
          write("#{dir}/remote", value)
          { "base" => old, "local" => local }.each do |label, text|
            write("#{dir}/#{label}", text)
            diff, status = Open3.capture2("diff", "-u", "-L", "#{label}/#{key}", "-L", "remote/#{key}",
                                          "#{dir}/#{label}", "#{dir}/remote")
            raise DriftError, "diff failed" unless [0, 1].include?(status.exitstatus)
            puts diff
          end
        end
      else
        puts "base #{old.inspect}", "local #{local.inspect}", "remote #{value.inspect}"
        delete.concat(files.map { |file| "#{root}/#{file}" })
        remote.dig("languages", language, "images", name).each_with_index do |image, i|
          stem = kind == "image" ? name : "#{name}/#{i + 1}_#{language}"
          fetch << { "url" => image.fetch("url"), "sha256" => image.fetch("sha256"), "path" => "#{root}/#{language}/images/#{stem}" }
        end
      end
    end
    write("#{out}/fetch.json", JSON.pretty_generate(fetch))
    write("#{out}/adopt.json", JSON.pretty_generate("delete" => delete))
    write("#{out}/drift.json", JSON.pretty_generate(verdicts))
  end

  def metadata_path(base, path)
    segments = path.split("/")
    unless ROLES.values.any? { |root| path.start_with?("#{root}/") } && (segments & ["", ".", ".."]).empty?
      raise DriftError, "refusing path outside the metadata trees: #{path}"
    end
    segments.reduce(base) do |prefix, part|
      full = File.join(prefix, part)
      raise DriftError, "refusing symlink #{full}" if File.symlink?(full)
      full
    end
  end

  def adopt(repo, out)
    delete = JSON.parse(File.read("#{out}/adopt.json")).fetch("delete").map { |p| metadata_path(repo, p) }
    JSON.parse(File.read("#{out}/fetch.json")).each do |item|
      path = metadata_path(out, item.fetch("path"))
      matches = EXTENSIONS.map { |ext| "#{path}.#{ext}" }.select { |p| File.file?(p) && !File.symlink?(p) }
      unless matches.size == 1
        raise DriftError, "missing or ambiguous downloaded image #{path}"
      end
    end
    sources = Dir.glob("fastlane/**/*", base: out).select { |p| File.file?(File.join(out, p)) }
    copies = sources.map { |p| [metadata_path(out, p), metadata_path(repo, p)] }
    delete.each { |file| File.unlink(file) if File.exist?(file) }
    copies.each { |source, target| write(target, File.binread(source)) }
    puts "adopted: deleted #{delete.size} files, copied #{sources.inspect}"
    0
  end

  def main(argv)
    options = {}
    OptionParser.new do |opts|
      %w[role plan-out plan remote out].each { |key| opts.on("--#{key} VALUE") { |s| options[key] = s } }
      opts.on("--allow-overwrite") { options["allow"] = true }
      opts.on("--self-test") do
        require_relative "release_self_test"
        return ReleaseSelfTest.listing_drift(self)
      end
    end.parse!(argv)
    raise DriftError, "expected plan, decide or adopt" unless argv.length == 1
    role = options["role"]
    case argv.first
    when "adopt" then adopt(ROOT, options.fetch("out"))
    when "plan"
      planned, items = plan(ROOT, role)
      raise DriftError, "zero compared items" if items.empty?
      write(options.fetch("plan-out"), JSON.pretty_generate(planned))
      puts "plan: #{items.size} compared items for #{role}: #{items.keys.sort.inspect}"
      0
    when "decide"
      decide(ROOT, role, JSON.parse(File.read(options.fetch("plan"))), JSON.parse(File.read(options.fetch("remote"))),
             options.fetch("out"), options["allow"])
    else raise DriftError, "unknown command"
    end
  rescue DriftError, SystemCallError, KeyError, JSON::ParserError, ArgumentError, TypeError, OptionParser::ParseError => e
    puts "LISTING ERROR (exit 2): #{e.message}"
    2
  end
end

exit ListingDrift.main(ARGV) if $PROGRAM_NAME == __FILE__
