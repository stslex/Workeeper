# frozen_string_literal: true

require "json"
require "open3"
require "shellwords"
require "timeout"

# PreToolUse filters command intent. GitHub verifies the resulting commit.
module SignedCommits
  extend self
  COMMITS = %w[commit commit-tree merge cherry-pick revert rebase am pull].freeze
  GLOBAL_VALUES = %w[-C -c --git-dir --work-tree --namespace --exec-path --config-env].freeze
  FALSE_VALUES = %w[false 0 no off].freeze

  def local_signing?
    Timeout.timeout(10) do
      out, status = Open3.capture2("git", "config", "--local", "--get", "commit.gpgsign")
      status.success? && %w[true 1 yes on].include?(out.strip.downcase)
    end
  end

  def commands(line)
    # Keep quoted command separators inside their argument, even without surrounding spaces.
    normalized = line.gsub(/\\.|'(?:[^']*)'|"(?:\\.|[^"\\])*"|(?<![^|&; \t\n])#[^\n]*|[|&;\n]+/m) do |part|
      case part
      when /\A#/ then " "
      when /\A[|&;\n]/ then "\0"
      else part
      end
    end
    normalized.split("\0").map { |command| Shellwords.split(command) }
  rescue ArgumentError
    raise "cannot parse a compound Git command" if line.match?(/\bgit\b/) && line.match?(/\b(?:#{COMMITS.join('|')})\b/)
    []
  end

  def check_git(tokens)
    settings = []
    while tokens.first&.start_with?("-")
      option = tokens.shift
      value = tokens.shift if GLOBAL_VALUES.include?(option)
      settings << value if option == "-c"
      settings << option[2..] if option.start_with?("-c") && option.size > 2
    end
    subcommand = tokens.shift
    if subcommand == "config"
      args = tokens.join(" ").downcase
      raise "refusing to disable commit.gpgsign" if args.include?("commit.gpgsign") && args.match?(/\b(false|0|no|off)\b/)
    end
    return unless COMMITS.include?(subcommand)
    disabled = settings.compact.any? do |setting|
      key, _, value = setting.partition("=")
      key.strip.casecmp?("commit.gpgsign") && FALSE_VALUES.include?(value.strip.downcase)
    end
    raise "git #{subcommand} disables signing" if disabled || tokens.include?("--no-gpg-sign")
    return if %w[cherry-pick revert].include?(subcommand) && (tokens & %w[--no-commit -n]).any?
    return if subcommand == "merge" && (tokens & %w[--ff-only --abort --continue]).any?
    return if %w[rebase cherry-pick revert am].include?(subcommand) && (tokens & %w[--abort --quit --skip]).any?
    if subcommand == "pull"
      raise "use git pull --ff-only or fetch and integrate with a signed command" unless tokens.include?("--ff-only")
      return
    end
    raise "enable signing with git config --local commit.gpgsign true" unless local_signing?
    signed = tokens.take_while { |arg| arg != "--" }.any? do |arg|
      arg.start_with?("-S") || (subcommand != "commit-tree" && (arg == "--gpg-sign" || arg.start_with?("--gpg-sign=")))
    end
    raise "git #{subcommand} must sign explicitly with -S. Lowercase -s only adds a trailer." unless signed
  end

  def check(payload)
    return unless [nil, "Bash"].include?(payload["tool_name"])
    line = payload.dig("tool_input", "command")
    return unless line.is_a?(String)
    commands(line).each do |argv|
      argv.each_with_index do |token, index|
        check_git(argv.drop(index + 1)) if File.basename(token) == "git"
      end
    end
  end
end

if $PROGRAM_NAME == __FILE__
  begin
    raw = $stdin.read
    SignedCommits.check(raw.strip.empty? ? {} : JSON.parse(raw))
  rescue StandardError => e
    warn "[require-signed-commits] #{e.is_a?(RuntimeError) ? e.message : "cannot verify command (#{e.class})"}"
    exit 2
  end
end
