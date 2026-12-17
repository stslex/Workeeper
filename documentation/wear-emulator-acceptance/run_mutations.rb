#!/usr/bin/env ruby
# SPDX-License-Identifier: GPL-3.0-only
require "open3"
require "optparse"
require "pathname"
require "rbconfig"
require "rexml/document"
require_relative "acceptance_model"

module RunMutations
  extend self
  ROOT = Pathname(__dir__).realpath.parent.parent

  def is_assertion_test_failure(test)
    failures = test.get_elements("failure")
    return false if failures.empty? || test.elements["error"] || test.elements["skipped"]
    failures.all? { |failure| is_assertion_failure(failure) }
  end

  def is_assertion_failure(failure)
    declared_type = failure.attributes["type"].to_s.strip
    return AcceptanceModel::ASSERTION_TYPES.include?(declared_type) unless declared_type.empty?

    # Connected-test XML may omit type. Only the leading exception can establish an assertion.
    reported_type = failure.text.to_s.strip.lines.first.to_s.partition(":").first.strip
    AcceptanceModel::ASSERTION_TYPES.include?(reported_type)
  end

  def matching_failures(control, directory, began)
    matches = []
    root = ROOT / control.fetch("xml_root", "app/wear/build")
    root.glob("**/TEST-*.xml").each do |path|
      next if path.mtime < began
      contents = path.binread
      REXML::Document.new(contents).elements.each("//testcase") do |node|
        next unless node.attributes["classname"] == control.fetch("expected_class") &&
                    node.attributes["name"] == control.fetch("expected_method")
        target = directory / "xml-#{Digest::SHA256.hexdigest(path.to_s)[0, 8]}.xml"
        target.binwrite(contents)
        failures = node.get_elements("failure").map { |f| f.attributes["message"].to_s + f.text.to_s }.join("\n")
        matches << (is_assertion_test_failure(node) && failures.include?(control.fetch("expected_assertion", "")))
      end
    end
    matches
  end

  def execute(control, directory)
    directory.mkdir
    source = ROOT / control.fetch("file")
    before = source.binread
    began = Time.now
    command = [RbConfig.ruby, "documentation/mockups/mutation_harness.rb", "--name", control.fetch("name"),
               "--file", control.fetch("file"), "--find", control.fetch("find"), "--replace", control.fetch("replace"),
               "--task", control.fetch("task"), "--expect", "RED"]
    out, err, status = Open3.capture3(*command, chdir: ROOT.to_s)
    output = out + err
    (directory / "harness.log").write(output)
    (directory / "command.json").write(JSON.pretty_generate(command) + "\n")
    restored = source.binread == before
    matches = matching_failures(control, directory, began)
    summaries = output.scan(/(\d+) actionable tasks?: (\d+) executed([^\n]*)/)
    fresh = summaries.size == 1 && summaries[0][0] == summaries[0][1] && summaries[0][2].strip.empty?
    valid = status.success? && restored && fresh && matches == [true]
    { "name" => control["name"], "verdict" => valid ? "RED" : "INVALID", "restored" => restored,
      "fresh_executed_summary" => fresh, "expected_assertions" => matches.size,
      "source_sha256" => Digest::SHA256.hexdigest(before) }
  end

  def main(argv)
    cases_path = output = nil
    only = []
    options = OptionParser.new do |parser|
      parser.on("--cases FILE") { |s| cases_path = Pathname(s) }
      parser.on("--output DIR") { |s| output = Pathname(s) }
      parser.on("--only NAME") { |s| only << s }
    end
    abort options.to_s unless options.parse(argv).empty? && cases_path && output
    cases = JSON.parse(cases_path.read)
    unless only.empty?
      cases.select! { |control| only.include?(control.fetch("name")) }
      abort "Unknown control name" unless cases.map { |control| control["name"] }.to_set == only.to_set
    end
    output.dirname.mkpath
    output.mkdir
    results = []
    cases.each do |control|
      record = execute(control, output / control.fetch("name"))
      results << record
      puts JSON.generate(record)
      $stdout.flush
      (output / "results.json").write(JSON.pretty_generate(results) + "\n")
      abort "Source restoration failed. Stopped without attempting a hand revert" unless record["restored"]
    end
    results.any? && results.all? { |row| row["verdict"] == "RED" }
  end
end

exit RunMutations.main(ARGV) if $PROGRAM_NAME == __FILE__
