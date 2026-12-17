# frozen_string_literal: true

require "yaml"
require "open3"
require "shellwords"
require "tmpdir"
require "minitest/autorun"

# Only parse the typed Actions expressions used by these workflows. Never eval workflow text.
class WorkflowExpression
  PRECEDENCE = { "||" => 1, "&&" => 2, "==" => 3, "!=" => 3 }.freeze

  def initialize(expression, context, success:, cancelled:)
    @context = context
    @tokens = expression.strip.sub(/\A\$\{\{(.*)\}\}\z/m, '\1')
                        .scan(/'(?:''|[^'])*'|[a-zA-Z_][\w.-]*(?:\(\))?|&&|\|\||==|!=|\S/)
    @status = { "always()" => true, "cancelled()" => cancelled, "success()" => success && !cancelled }
  end

  def result
    implicit = (@tokens & @status.keys).empty?
    value = parse
    raise "unexpected tokens #{@tokens.inspect}" unless @tokens.empty?
    (!implicit || @status.fetch("success()")) && value
  end

  private

  def truthy?(value)
    value && value != "" && value != 0
  end

  def atom
    token = @tokens.shift
    case token
    when "("
      value = parse
      raise "missing closing parenthesis" unless @tokens.shift == ")"
      value
    when "!" then !truthy?(atom)
    when /\A'.*'\z/m then token[1...-1].gsub("''", "'")
    when "true", "false" then token == "true"
    else @status.fetch(token) { @context.fetch(token) }
    end
  end

  def parse(priority = 0)
    left = atom
    while PRECEDENCE.fetch(@tokens.first, -1) >= priority
      op = @tokens.shift
      right = parse(PRECEDENCE.fetch(op) + 1)
      case op
      when "&&" then left = right if truthy?(left)
      when "||" then left = right unless truthy?(left)
      else
        raise "unsupported coercion" unless left.class == right.class || ([left, right] - [true, false]).empty?
        equal = left.is_a?(String) ? left.casecmp?(right) : left == right
        left = op == "==" ? equal : !equal
      end
    end
    left
  end
end

class WorkflowTest < Minitest::Test
  ROOT = File.expand_path("../..", __dir__)

  def workflow(name)
    doc = YAML.safe_load(File.read(File.join(ROOT, ".github/workflows/#{name}.yml")))
    doc["on"] = doc.delete(true) if doc.key?(true)
    doc
  end

  def evaluate(expression, context = {}, success: true, cancelled: false)
    WorkflowExpression.new(expression, context, success: success, cancelled: cancelled).result
  end

  def only(items, &block)
    matches = items.select(&block)
    assert_equal 1, matches.length
    matches.first
  end

  def checkout(job)
    only(job.fetch("steps")) { |s| s["uses"].to_s.start_with?("actions/checkout@") }
  end

  def unconditional(item)
    refute item.key?("if")
    refute item["continue-on-error"]
  end
end

class DisposableRepoTest < WorkflowTest
  def setup
    @repo = Dir.mktmpdir
    @env = { "PATH" => ENV.fetch("PATH"), "HOME" => @repo, "GIT_CONFIG_NOSYSTEM" => "1",
             "GIT_CONFIG_GLOBAL" => File::NULL, "GIT_AUTHOR_NAME" => "Test",
             "GIT_AUTHOR_EMAIL" => "test@example.invalid", "GIT_COMMITTER_NAME" => "Test",
             "GIT_COMMITTER_EMAIL" => "test@example.invalid" }
  end

  def teardown
    FileUtils.remove_entry_secure(@repo)
  end

  def command(*args, env: {})
    out, err, status = Open3.capture3(@env.merge(env), *args, chdir: @repo, unsetenv_others: true)
    raise "exit #{status.exitstatus} #{err}" unless status.success?
    out
  end

  def git(*args)
    command("git", *args).strip
  end
end
