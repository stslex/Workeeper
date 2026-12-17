# frozen_string_literal: true

require "json"
require_relative "workflow_expressions"

class SignedCommitsTest < DisposableRepoTest
  def setup
    super
    git("init", "--quiet")
    git("config", "--local", "commit.gpgsign", "true")
  end

  def verdict(line, tool = "Bash")
    hook = "#{ROOT}/.claude/hooks/require-signed-commits.rb"
    payload = JSON.generate(tool_name: tool, tool_input: { command: line })
    _, _, status = Open3.capture3(@env, RbConfig.ruby, hook, stdin_data: payload, chdir: @repo, unsetenv_others: true)
    status.exitstatus
  end

  def test_signed_commands_and_non_writing_modes
    ["git commit -S -m 'quoted ; message'", "git -C . commit-tree -Skey HEAD", "git pull --ff-only",
     "git merge --abort", "git cherry-pick -n HEAD", "git rebase --quit", "git -c foo=bar revert --gpg-sign=key",
     "git config --local commit.gpgsign true", "git diff && git log"].each { |line| assert_equal 0, verdict(line), line }
    assert_equal 0, verdict("git commit", "Read")
  end

  def test_unsigned_and_ambiguous_commits_are_blocked
    ["git commit -s", "git commit-tree --gpg-sign HEAD", "git pull", "git commit -S --no-gpg-sign",
     "echo ticket#42 && git commit -m demo", "git commit -S -m ';' --no-gpg-sign",
     "git status;git commit", "git commit\nwhoami -S", "git commit -m 'unclosed",
     "git -c commit.gpgSign=false commit -S", "git -ccommit.gpgSign=0 merge -S",
     "git config commit.gpgsign off"].each { |line| assert_equal 2, verdict(line), line }
    git("config", "--local", "commit.gpgsign", "false")
    assert_equal 2, verdict("git commit -S")
  end
end
