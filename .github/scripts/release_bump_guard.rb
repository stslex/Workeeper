# frozen_string_literal: true

require_relative "release_guard"

module ReleaseBumpGuard
  extend ReleaseGuard

  def self.decide(commit, parent, path)
    raise ArgumentError, "expected a commit object" unless commit.is_a?(Hash)
    verification = commit.dig("commit", "verification")
    raise ArgumentError, "missing commit.verification" unless verification.is_a?(Hash)
    verified = verification.fetch("verified")
    reason = verification["reason"]
    parents, files = commit.fetch_values("parents", "files")
    unless [parents, files].all? { |entries| entries.is_a?(Array) && entries.all? { |e| e.is_a?(Hash) } }
      raise ArgumentError, "expected lists of parents and files"
    end
    parents = parents.map { |entry| entry["sha"] }
    files = files.map { |entry| entry.values_at("filename", "status") }
    puts "commit #{commit['sha']}: verified=#{verified} reason=#{reason}",
         "parents: #{parents.inspect}", "files: #{files.inspect}"
    failed = []
    failed << "commit.verification.verified is #{JSON.generate(verified)}, not true" unless verified == true
    failed << "parents are #{parents.inspect}, expected only #{parent}" unless parents == [parent]
    failed << "files are #{files.inspect}, expected only a modification of #{path}" unless files == [[path, "modified"]]
    if failed.empty?
      ["PASS", "verified, one parent #{parent}, one modified file #{path}"]
    elsif %w[gpgverify_unavailable gpgverify_error].include?(reason)
      ["RETRY", "GitHub could not check the signature yet (verification.reason=#{reason})"]
    else
      ["FAIL", "#{failed.join(', ')} (verification.reason=#{reason})"]
    end
  end
end

if $PROGRAM_NAME == __FILE__
  exit ReleaseBumpGuard.main(ARGV, :commit, :parent, :path) { ReleaseSelfTest.release_bump_guard(ReleaseBumpGuard) }
end
