# frozen_string_literal: true

require "minitest/autorun"
require "tmpdir"
require_relative "kmp_native_cache_key"

class KmpNativeCacheKeyTest < Minitest::Test
  def setup
    @dir = Dir.mktmpdir
    @catalog = File.join(@dir, "libs.versions.toml")
    @targets = File.join(@dir, "kmp-native-targets.txt")
    File.write(@catalog, "[versions]\nkotlin = \"2.4.10\"\n")
    File.write(@targets, "iosArm64\niosSimulatorArm64\n")
  end

  def teardown
    FileUtils.remove_entry_secure(@dir)
  end

  def test_preserves_the_cache_key_for_linux
    prefix = "konan-Linux-kotlin-2.4.10-"
    assert_equal [prefix + "iosArm64-iosSimulatorArm64", prefix, prefix], KmpNativeCacheKey.cache_key(@dir, "Linux")
  end

  def test_includes_xcode_build_token_for_macos
    kotlin = "konan-macOS-kotlin-2.4.10-"
    prefix = "#{kotlin}xcode-17C529-"
    assert_equal [prefix + "iosArm64-iosSimulatorArm64", prefix, kotlin], KmpNativeCacheKey.cache_key(@dir, "macOS", "17C529")
  end

  def test_rejects_missing_or_invalid_xcode_build_token_on_macos
    [nil, "", "17C-529", "17C 529", "../bad"].each do |bad|
      assert_raises(ArgumentError) { KmpNativeCacheKey.cache_key(@dir, "macOS", bad) }
    end
  end

  def test_reads_xcode_build_token_from_xcodebuild_version
    assert_equal "17F123", KmpNativeCacheKey.read_xcode_build("Xcode 26.6\nBuild version 17F123\n")
    assert_raises(ArgumentError) { KmpNativeCacheKey.read_xcode_build("Xcode 26.6") }
  end

  def test_target_order_and_toml_format_do_not_change_key
    expected = KmpNativeCacheKey.cache_key(@dir, "Linux")
    File.write(@catalog, "[versions]\nkotlin=\"2.4.10\" # pinned\n[libraries]\nkotlin = \"irrelevant\"\n")
    File.write(@targets, "\niosSimulatorArm64\n  iosArm64\n")
    assert_equal expected, KmpNativeCacheKey.cache_key(@dir, "Linux")
  end

  def test_empty_duplicated_and_malformed_targets
    ["", "iosArm64\niosArm64", "iosArm64\ninvalid target"].each do |bad|
      File.write(@targets, bad)
      assert_raises(ArgumentError) { KmpNativeCacheKey.cache_key(@dir, "Linux") }
    end
  end

  def test_missing_input
    File.unlink(@targets)
    assert_raises(Errno::ENOENT) { KmpNativeCacheKey.cache_key(@dir, "Linux") }
  end

  def test_duplicate_kotlin_key
    File.write(@catalog, "[versions]\nkotlin = \"2.4.10\"\nkotlin = \"2.4.9\"\n")
    assert_raises(ArgumentError) { KmpNativeCacheKey.cache_key(@dir, "Linux") }
  end
end
