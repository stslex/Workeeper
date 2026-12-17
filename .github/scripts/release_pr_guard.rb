# frozen_string_literal: true

require_relative "release_guard"

module ReleasePrGuard
  extend ReleaseGuard

  def self.decide(pr, head)
    raise ArgumentError, "expected a PR object" unless pr.is_a?(Hash)
    number, mergeable, status, actual = pr.fetch_values("number", "mergeable", "mergeStateStatus", "headRefOid")
    values = "PR ##{number}: mergeable=#{mergeable} mergeStateStatus=#{status} headRefOid=#{actual} pinned=#{head}"
    puts values
    if actual == head && mergeable == "MERGEABLE" && %w[CLEAN HAS_HOOKS UNSTABLE].include?(status)
      ["PASS", "the release PR can merge at the pinned SHA"]
    elsif actual == head && [mergeable, status].include?("UNKNOWN")
      ["RETRY", "GitHub has not computed whether the PR can merge yet"]
    else
      ["FAIL", "the release PR cannot merge at the pinned SHA (#{values})"]
    end
  end
end

if $PROGRAM_NAME == __FILE__
  exit ReleasePrGuard.main(ARGV, :pr, :head) { ReleaseSelfTest.release_pr_guard(ReleasePrGuard) }
end
