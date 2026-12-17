# frozen_string_literal: true

require "json"
require "optparse"

module ReleaseGuard
  def run(file, *pins)
    decision, reason = decide(JSON.parse(File.read(file)), *pins)
    if decision == "FAIL"
      puts "DECISION FAIL: #{reason}"
      return 1
    end
    puts "reason: #{reason}", "DECISION #{decision}"
    decision == "PASS" ? 0 : 3
  rescue SystemCallError, JSON::ParserError, ArgumentError, KeyError, TypeError => e
    puts "DECISION ERROR (exit 2): #{e.message}"
    2
  end

  def main(argv, *keys)
    options = {}
    OptionParser.new do |parser|
      keys.each { |key| parser.on("--#{key} VALUE") { |s| options[key] = s } }
      parser.on("--self-test") { options[:test] = true }
    end.parse!(argv)
    raise OptionParser::InvalidArgument, argv.join(" ") unless argv.empty?
    if options[:test]
      require_relative "release_self_test"
      return yield
    end
    run(*keys.map { |key| options.fetch(key) { raise OptionParser::MissingArgument, "--#{key}" } })
  rescue OptionParser::ParseError => e
    warn e.message
    2
  end
end
