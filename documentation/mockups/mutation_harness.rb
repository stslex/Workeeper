#!/usr/bin/env ruby
# frozen_string_literal: true
# SPDX-License-Identifier: GPL-3.0-only

require "open3"
require "optparse"

module MutationHarness
  ROOT = File.expand_path("../..", __dir__)
  GRADLE_FLAGS = %w[--rerun-tasks --no-build-cache --no-configuration-cache --console=plain].freeze
  REUSE_MARKERS = %w[UP-TO-DATE FROM-CACHE].freeze
  NO_SUCH_TASK_MARKERS = ["Cannot locate tasks that match", "not found in root project", "Project directory"].freeze
  Result = Struct.new(:stdout, :stderr, :returncode)
  class HarnessError < StandardError; end

  ALPHA_SPEC = "core/ui/kit/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/ContinuityMotion.kt"
  APP_KT = "app/common/src/commonMain/kotlin/io/github/stslex/workeeper/AppRoot.kt"
  CASES = [
    [
      "continuity alpha spec collapses back onto `out`",
      ALPHA_SPEC,
      "    easing = motion.linear,",
      "    easing = motion.out,",
      ":core:ui:kit:testAndroidHostTest --tests *ContinuityMotionTest*"
    ],
    [
      "blank-start CTA stops withdrawing while a session runs (B27's guard)",
      "feature/all-trainings/src/commonMain/kotlin/io/github/stslex/workeeper/feature/all_trainings/" \
      "mvi/store/AllTrainingsStore.kt",
      "        val showStartBlank: Boolean get() = hasActiveSession.not()",
      "        val showStartBlank: Boolean get() = true",
      ":feature:all-trainings:testAndroidHostTest --tests *StartBlankGateTest*"
    ]
  ].freeze
  SELF_TEST = [
    [
      "SELF-TEST expect RED   — alpha duration mutation vs the gate that covers it",
      ALPHA_SPEC,
      "    durationMillis = motion.base,\n    easing = motion.linear,",
      "    durationMillis = motion.slow,\n    easing = motion.linear,",
      ":core:ui:kit:testAndroidHostTest --tests *ContinuityMotionTest*",
      "RED"
    ],
    [
      "SELF-TEST expect GREEN — toast wiring mutation, §10.4's documented hole",
      APP_KT,
      "hasAction = model.actionLabel != null,",
      "hasAction = false,",
      ":app:common:testAndroidHostTest",
      "GREEN"
    ]
  ].freeze

  def self.repo_root(root)
    real = File.realpath(root)
    unless File.file?(File.join(real, "settings.gradle.kts"))
      raise HarnessError, "derived repo root #{real} has no settings.gradle.kts"
    end
    real
  end

  def self.reused_outputs(output, task)
    needle = task.split.first
    output.each_line do |line|
      if line.match?(/^\d+ actionable tasks?:/) && line.match?(/\b[1-9]\d* (?:from cache|up-to-date)\b/)
        return line.strip
      end
      next unless line.start_with?("> Task ")

      path = line.split[2].to_s
      matches = needle.start_with?(":") ? path == needle : path.end_with?(":#{needle}")
      return line.strip if matches && REUSE_MARKERS.any? { |marker| line.include?(marker) }
    end
    nil
  end

  def self.classify(result, task)
    text = result.stdout + result.stderr
    lines = text.lines(chomp: true)
    not_found = lines.select { |line| NO_SUCH_TASK_MARKERS.any? { |marker| line.include?(marker) } }
    compile = lines.select { |line| line.start_with?("e: ") || line.include?("error:") }
    fails = lines.select { |line| line.include?("FAILED") && !line.include?("> Task") && !line.include?("BUILD") }
    reused = reused_outputs(text, task)

    if !not_found.empty?
      ["*** INVALID — NO SUCH GRADLE TASK, nothing ran ***", not_found.first(2)]
    elsif (empty = lines.grep(/No tests found for given includes|No matching tests found/)).any?
      ["*** INVALID — NO MATCHING TESTS, nothing ran ***", empty.first(2)]
    elsif !compile.empty?
      ["*** INVALID — DID NOT COMPILE, proves nothing ***", compile.first(4)]
    elsif reused
      ["*** INVALID — TASK OUTPUT REUSED, proves nothing ***", [reused]]
    elsif result.returncode != 0 && !fails.empty?
      ["RED (#{fails.size} test(s))", fails.first(8)]
    elsif result.returncode != 0
      ["RED (no named test — check)", lines.grep(/FAIL|Visual gate/).first(6)]
    else
      ["*** GREEN — GATE HOLE ***", []]
    end
  end

  def self.run_gradle(args, root)
    stdout, stderr, status = Open3.capture3(*args, chdir: root)
    raise HarnessError, "Gradle terminated by signal #{status.termsig}" if status.signaled?

    Result.new(stdout.scrub, stderr.scrub, status.exitstatus)
  end

  def self.safe_file?(path)
    File.realdirpath(path) == path && !File.symlink?(path) &&
      (!File.exist?(path) || (File.file?(path) && File.stat(path).nlink == 1))
  end

  def self.snapshot_path(root, rel)
    path = File.expand_path(rel, root)
    if rel.start_with?("/") || rel.split("/").include?("..") || !path.start_with?(root + "/") ||
       !File.file?(path) || !safe_file?(path)
      raise HarnessError, "expected a regular repository-relative file without links: #{rel}"
    end
    path
  end

  def self.case(name, rel, old, replacement, task, record = nil, root: ROOT, runner: method(:run_gradle))
    root = repo_root(root)
    path = snapshot_path(root, rel)
    raise HarnessError, "empty --task or --find" if task.strip.empty? || old.empty?

    before = File.binread(path)
    mode = File.stat(path).mode & 0o7777
    anchor = old.b
    count = before.scan(anchor).length
    if count != 1
      verdict = "*** SKIPPED — anchor matched #{count} times, expected 1 ***"
      puts "\n=== #{name} -> #{verdict}"
      $stdout.flush
      return verdict
    end

    begin
      # Block replacement keeps literal backslashes and capture references intact.
      File.binwrite(path, before.sub(anchor) { replacement.b })
      # A daemon can retain a rule JAR loaded before this mutation.
      stopped = runner.call(["./gradlew", "--stop"], root)
      raise HarnessError, "Gradle --stop failed: #{stopped.stderr}" unless stopped.returncode == 0

      result = runner.call(["./gradlew", *task.split, *GRADLE_FLAGS], root)
      record.call(result) if record
    ensure
      # Preserve the pre-run working copy, including uncommitted bytes and CRLF.
      raise HarnessError, "RESTORE FAILED for #{rel}: path now contains a link or special file" unless safe_file?(path)

      File.binwrite(path, before)
      File.chmod(mode, path) unless (File.stat(path).mode & 0o7777) == mode
      unless File.binread(path) == before && (File.stat(path).mode & 0o7777) == mode
        raise HarnessError, "RESTORE FAILED for #{rel}"
      end
    end

    verdict, detail = classify(result, task)
    puts "\n=== #{name} -> #{verdict}"
    detail.each { |line| puts "      #{line.strip}" }
    summary = (result.stdout + result.stderr).lines.grep(/ actionable task/).last
    puts "      #{summary.strip}" if summary
    $stdout.flush
    verdict
  end

  def self.self_test(root:, runner:)
    puts "Proving the harness discriminates. One mutation, two detectors, opposite verdicts."
    bad = 0
    SELF_TEST.each do |name, rel, old, replacement, task, expected|
      verdict = self.case(name, rel, old, replacement, task, root: root, runner: runner)
      ok = verdict.include?(expected)
      puts "      expected #{expected}: #{ok ? 'OK' : '*** HARNESS FAILED ***'}"
      bad += 1 unless ok
    end
    if bad.positive?
      puts "\n*** #{bad} self-test case(s) wrong — do not trust any verdict from this run ***"
      return 1
    end
    puts "\nHarness discriminates: it can say RED and it can say GREEN, on demand."
    0
  end

  def self.one_shot(options, root:, runner:)
    missing = %i[find replace task].reject { |key| options.key?(key) }
    unless missing.empty?
      raise HarnessError, "--file needs #{missing.map { |key| "--#{key}" }.join(', ')} as well"
    end
    name = options[:name] || "one-shot: #{options[:file]}"
    verdict = self.case(name, options[:file], options[:find], options[:replace], options[:task],
                        root: root, runner: runner)
    if verdict.include?("SKIPPED")
      puts "      the tree is untouched — nothing was measured"
      return 2
    end
    return 0 unless options[:expect]

    ok = verdict.include?(options[:expect])
    puts "      expected #{options[:expect]}: #{ok ? 'OK' : '*** UNEXPECTED VERDICT ***'}"
    ok ? 0 : 1
  end

  def self.main(argv = ARGV, root: ROOT, runner: method(:run_gradle))
    options = {}
    parser = OptionParser.new do |opts|
      opts.banner = "Usage: ruby mutation_harness.rb [--self-test | --file PATH --find TEXT --replace TEXT --task TASK]"
      opts.on("--self-test", "Run both calibration cases") { options[:self_test] = true }
      opts.on("--file PATH", "Repository-relative path to mutate") { |s| options[:file] = s }
      opts.on("--find TEXT", "Anchor that occurs exactly once") { |s| options[:find] = s }
      opts.on("--replace TEXT", "Literal replacement") { |s| options[:replace] = s }
      opts.on("--task TASK", "Gradle task and arguments") { |s| options[:task] = s }
      opts.on("--name NAME", "Verdict label") { |s| options[:name] = s }
      opts.on("--expect VERDICT", "RED, GREEN or INVALID") do |s|
        raise OptionParser::InvalidArgument, s unless %w[RED GREEN INVALID].include?(s)

        options[:expect] = s
      end
      opts.on("-h", "--help") { options[:help] = true }
    end
    args = parser.parse(argv)
    raise OptionParser::InvalidArgument, args.join(" ") unless args.empty?
    if options[:help]
      puts parser
      return 0
    end

    root = repo_root(root)
    return self_test(root: root, runner: runner) if options[:self_test]
    return one_shot(options, root: root, runner: runner) if options.key?(:file)
    raise OptionParser::MissingArgument, "--file" unless options.empty?
    raise HarnessError, "no cases registered — add entries to CASES" if CASES.empty?

    puts "Repo root: #{root}"
    CASES.each { |entry| self.case(*entry, root: root, runner: runner) }
    0
  rescue OptionParser::ParseError => e
    warn "mutation_harness: #{e.message}"
    2
  rescue HarnessError, SystemCallError => e
    warn "mutation_harness: #{e.message}"
    1
  end
end

exit MutationHarness.main if $PROGRAM_NAME == __FILE__
