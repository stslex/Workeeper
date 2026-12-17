# frozen_string_literal: true

require "open3"
require_relative "version_catalog"

# This runs before Gradle resolves Kotlin/Native. Accept only the catalog's pinned string form.
module KmpNativeCacheKey
  module_function

  def read_xcode_build(output = nil)
    unless output
      output, status = Open3.capture2("xcodebuild", "-version")
      raise "xcodebuild -version failed" unless status.success?
    end
    token = output[/^\s*Build version\s+(\S+)\s*$/, 1]
    validate_xcode(token)
  end

  def validate_xcode(token)
    raise ArgumentError, "invalid or missing Xcode build token" unless token.is_a?(String) && token.match?(/\A[A-Za-z0-9]+\z/)
    token
  end

  def cache_key(dir, os, build = nil)
    raise ArgumentError, "invalid RUNNER_OS" unless %w[Linux macOS Windows].include?(os)
    version = VersionCatalog.read(File.join(dir, "libs.versions.toml"), "kotlin").first
    targets = File.readlines(File.join(dir, "kmp-native-targets.txt")).map(&:strip).reject(&:empty?)
    if targets.empty? || targets.uniq != targets || targets.any? { |s| !s.match?(/\A[a-z][A-Za-z0-9]*\z/) }
      raise ArgumentError, "kmp-native-targets.txt must contain unique target identifiers"
    end
    kotlin = "konan-#{os}-kotlin-#{version}-"
    prefix = os == "macOS" ? "#{kotlin}xcode-#{validate_xcode(build)}-" : kotlin
    [prefix + targets.sort.join("-"), prefix, kotlin]
  end
end

if $PROGRAM_NAME == __FILE__
  begin
    os = ENV.fetch("RUNNER_OS")
    build = KmpNativeCacheKey.read_xcode_build if os == "macOS"
    key, prefix, kotlin = KmpNativeCacheKey.cache_key("gradle", os, build)
    File.open(ENV.fetch("GITHUB_OUTPUT"), "a") do |file|
      file.puts "key=#{key}", "prefix=#{prefix}", "kotlin_prefix=#{kotlin}"
    end
    puts "key=#{key}"
  rescue StandardError => e
    abort "Cannot compute Kotlin/Native cache key: #{e.message}"
  end
end
