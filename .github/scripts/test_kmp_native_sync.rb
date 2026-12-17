# frozen_string_literal: true

require_relative "ios_test_support"
require "prove_ios_install_epoch_sync"

class NativeSyncTraceTest < IosEvidenceTest
  def setup
    @simulator = "owned-simulator"
    @nonce = "run-nonce"
    @directory = "/Devices/owned-simulator/data/tmp/fresh/WorkeeperInstallation"
    candidate = "#{@directory}/candidate"
    @rows = [
      ["activate", "", "", 0, false, 0],
      ["openat", candidate, "", 12, false, 0],
      ["write", candidate, "", 12, false, 36],
      ["fsync", candidate, "", 12, false, 36],
      ["linkat", candidate, "#{@directory}/install_epoch", 12, false, 36],
      ["fsync", @directory, "", 11, true, 0],
      ["unlinkat", candidate, "", 12, false, 36],
      ["fsync", @directory, "", 11, true, 0]
    ].map do |op, path, target, inode, directory, size|
      {
        "operation" => op, "path" => path, "target" => target, "inode" => inode,
        "directory" => directory, "regular" => !directory && inode == 12, "size" => size,
        "device" => 1, "result" => { "write" => 36, "openat" => 7 }.fetch(op, 0),
        "create" => op == "openat", "exclusive" => op == "openat", "no_follow" => op == "openat",
        "errno" => 0, "pid" => 42, "nonce" => @nonce
      }
    end
  end

  def check(records)
    numbered = records.each_with_index.map { |row, i| row.merge("sequence" => i + 1) }
    ProveIosInstallEpochSync.validate_operations(numbered, @nonce, @simulator)
  end

  def test_completed_real_operation_protocol
    assert_includes check(@rows), "before publication"
  end

  def test_every_durability_boundary_is_required
    @rows.each_index do |i|
      altered = @rows.dup
      altered.delete_at(i)
      rejects(nil, "removed row #{i}") { check(altered) }
    end
  end

  def test_cleanup_sync_cannot_stand_in_for_publication_sync
    @rows.delete_at(5)
    rejects(/publication directory/) { check(@rows) }
  end

  def test_reordered_candidate_and_directory_sync_fail
    [[1, 2], [2, 3], [3, 4], [4, 5], [6, 7]].each do |i, j|
      altered = @rows.dup
      altered[i], altered[j] = altered[j], altered[i]
      rejects(nil, "swapped rows #{i}, #{j}") { check(altered) }
    end
  end

  def test_wrong_nonce_process_file_or_result_fail
    [
      [2, "nonce", "old"], [3, "pid", 43], [3, "inode", 13], [3, "result", -1],
      [4, "result", -1], [5, "result", -1], [6, "result", -1], [7, "inode", 13],
      [3, "size", 35], [2, "result", 0], [2, "inode", 14], [1, "result", -1],
      [1, "inode", 13], [1, "regular", false], [1, "size", 1]
    ].each do |i, key, value|
      altered = @rows.dup
      altered[i] = @rows[i].merge(key => value)
      rejects(nil, "row #{i}, #{key}=#{value.inspect}") { check(altered) }
    end
  end

  def test_writes_through_the_published_alias_cannot_follow_sync
    @rows.insert(6, @rows[2].merge("path" => "#{@directory}/install_epoch"))
    rejects(/candidate write followed fsync/) { check(@rows) }
  end

  def test_creation_flags_are_individually_required
    %w[create exclusive no_follow].each do |flag|
      altered = @rows.dup
      altered[1] = @rows[1].merge(flag => false)
      rejects(/exclusive and symlink-safe/, flag) { check(altered) }
    end
  end

  def test_extra_open_flags_do_not_reject_required_flag_subset
    @rows[1]["flags"] = 12_345
    assert_includes check(@rows), "before publication"
  end

  def test_duplicate_successful_candidate_open_is_ambiguous
    @rows.insert(2, @rows[1].dup)
    rejects(/ambiguous candidate creation/) { check(@rows) }
  end

  def test_equivalent_candidate_name_and_fixture_root
    @rows.each do |row|
      row["path"] = row["path"].sub("/fresh/", "/renamed/").sub("/candidate", "/other-owned-name")
      row["target"] = row["target"].sub("/fresh/", "/renamed/")
    end
    assert_includes check(@rows), "before publication"
  end
end
