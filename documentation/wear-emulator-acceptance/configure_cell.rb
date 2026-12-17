#!/usr/bin/env ruby
# SPDX-License-Identifier: GPL-3.0-only
require "optparse"
require "pathname"
require "rexml/document"
require_relative "acceptance_model"

module ConfigureCell
  extend self
  class CommandFailed < RuntimeError; end

  TAGS = { "en" => "en-US", "ru" => "ru-RU" }.freeze
  QUALIFIERS = { "en-US" => "en-rUS", "ru-RU" => "ru-rRU" }.freeze
  PACKAGES = %w[io.github.stslex.workeeper io.github.stslex.workeeper.dev].freeze
  SETTINGS = { "font_scale" => "system", "ambient_enabled" => "global", "screen_off_timeout" => "system",
               "stay_on_while_plugged_in" => "global", "ambient_tilt_to_wake" => "global" }.freeze

  def locale_configuration_matches(raw, tag)
    declarations = raw.scan(/^[ \t]*config:[^\r\n]*$/)
    return false unless declarations.size == 1

    match = /\A[ \t]*config: (?:(?:mcc[0-9]+|mnc[0-9]+)-)*(en-rUS|ru-rRU)-[^\r\n]+\z/.match(declarations.first)
    !!match && match[1] == QUALIFIERS.fetch(tag)
  end

  def locale_needs_reload(setting, prop, effective, tag)
    setting.strip != tag || prop.strip != tag || !locale_configuration_matches(effective, tag)
  end

  def plain_attributes(node)
    node.attributes.to_a.to_h { |attribute| [attribute.expanded_name, attribute.value] }
  end

  def persisted_locale(raw)
    declaration = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>"
    raise "Missing observed XML declaration from abx2xml" unless raw.start_with?(declaration)
    body = raw.delete_prefix(declaration)
    raise "Unexpected declaration or markup in settings fragments" if body.include?("<?") || body.include?("<!")

    root = REXML::Document.new("<persisted-settings>#{body}</persisted-settings>").root
    children = root.elements.to_a
    unless [%w[settings], %w[settings namespaceHashes]].include?(children.map(&:expanded_name)) &&
           children.all? { |node| node.namespace.empty? }
      raise "Expected settings and at most one following namespaceHashes root"
    end
    raise "Unexpected text outside persisted settings roots" unless root.texts.all? { |node| node.value.strip.empty? }

    settings = children.first
    version = plain_attributes(settings)["version"].to_s
    unless version.match?(/\A[0-9]+\z/) && settings.texts.all? { |node| node.value.strip.empty? }
      raise "Missing settings version or unexpected settings text"
    end
    entries = settings.elements.to_a
    if entries.any? { |node| node.expanded_name != "setting" || !node.namespace.empty? || node.has_elements? || !node.text.to_s.strip.empty? }
      raise "Malformed direct setting entries"
    end
    locales = entries.map { |node| plain_attributes(node) }.select { |attrs| attrs["name"] == "system_locales" }
    unless locales.size == 1 && locales[0]["value"] && !locales[0]["valueBase64"]
      raise "Expected one direct system_locales with a plain value"
    end
    value = locales[0]["value"]
    raise "Persisted locale is outside the acceptance languages" unless TAGS.value?(value)
    value
  rescue REXML::ParseException
    raise "Malformed persisted settings fragments"
  end

  def monotonic
    Process.clock_gettime(Process::CLOCK_MONOTONIC)
  end

  def run(argv)
    out, err, status = WearCommand.capture(argv, 45)
    out.force_encoding("UTF-8")
    err.force_encoding("UTF-8")
    yield out, err, status&.exitstatus if block_given?
    raise CommandFailed, "Failed #{argv.inspect}: #{err}" unless status&.success?
    out
  end

  def locale_state(adb)
    { "system_locales" => adb.call("shell", "settings", "--user", "0", "get", "system", "system_locales"),
      "property" => adb.call("shell", "getprop", "persist.sys.locale"),
      "effective" => adb.call("shell", "am", "get-config") }
  end

  def configure_api30_locale(adb, tag, receipt)
    raise "API30 locale setup requires user 0" unless adb.call("shell", "am", "get-current-user") == "0"

    before = receipt["locale_before"] = locale_state(adb)
    reload = locale_needs_reload(before["system_locales"], before["property"], before["effective"], tag)
    receipt["framework_reload"] = reload
    if reload
      response = adb.call("root")
      if response.include?("cannot run as root")
        raise "API30 requires the official userdebug image for system locale changes"
      end
      adb.call("wait-for-device")
      adb.call("shell", "setprop", "persist.sys.locale", tag)
      adb.call("shell", "settings", "--user", "0", "put", "system", "system_locales", tag)
      persistence_deadline = monotonic + 90
      loop do
        raw = adb.call("exec-out", "abx2xml", "/data/system/users/0/settings_system.xml", "-")
        if persisted_locale(raw) == tag
          receipt["persisted_locale_before_restart"] = tag
          break
        end
        raise "Requested locale was not committed. Framework was not stopped" if monotonic >= persistence_deadline
        sleep(0.1)
      end
      adb.call("shell", "stop")
      adb.call("shell", "start")
      deadline = monotonic + 90
      loop do
        begin
          break if locale_configuration_matches(adb.call("shell", "am", "get-config"), tag)
        rescue CommandFailed
          # The activity service can be unavailable during a framework restart.
        end
        raise "Requested framework locale did not appear after restart" if monotonic >= deadline
        sleep(1)
      end
    end
    after = receipt["locale_after"] = locale_state(adb)
    user = after["user"] = adb.call("shell", "am", "get-current-user")
    if user != "0" || locale_needs_reload(after["system_locales"], after["property"], after["effective"], tag)
      raise "Locale setting, property, effective configuration or user disagrees"
    end
  end

  def configure(adb, args, receipt)
    api = Integer(adb.call("shell", "getprop", "ro.build.version.sdk"), 10)
    raise "Unexpected API #{api}" unless [30, 36].include?(api)
    receipt["api"] = api
    receipt["before"] = SETTINGS.to_h { |key, table| [key, adb.call("shell", "settings", "get", table, key)] }
    tag = TAGS.fetch(args[:locale])
    if api >= 33
      adb.call("shell", "cmd", "locale", "set-app-locales", args[:package], "--user", "0", "--locales", tag)
      receipt["app_locales"] = adb.call("shell", "cmd", "locale", "get-app-locales", args[:package], "--user", "0")
    else
      configure_api30_locale(adb, tag, receipt)
    end
    adb.call("shell", "settings", "put", "system", "font_scale", args[:scale])
    receipt["battery_before"] = adb.call("shell", "dumpsys", "battery")
    adb.call("shell", "dumpsys", "battery", "unplug")
    receipt["battery_after"] = adb.call("shell", "dumpsys", "battery")
    %w[AC USB Wireless].each do |source|
      unless receipt["battery_after"].match?(/^\s*#{source} powered: false\s*$/)
        raise "Emulator still reports #{source} power after unplug"
      end
    end
    adb.call("shell", "settings", "put", "global", "ambient_enabled", "1")
    if args[:disable_tilt]
      adb.call("shell", "settings", "put", "global", "ambient_tilt_to_wake", "0")
      receipt["tilt_to_wake"] = adb.call("shell", "settings", "get", "global", "ambient_tilt_to_wake")
      raise "Tilt-to-wake workaround did not take effect" unless receipt["tilt_to_wake"] == "0"
    end
    adb.call("shell", "settings", "put", "system", "screen_off_timeout", args[:timeout])
    receipt["screen_timeout_ms"] = adb.call("shell", "settings", "get", "system", "screen_off_timeout")
    raise "Requested screen timeout did not take effect" unless receipt["screen_timeout_ms"] == args[:timeout]
    adb.call("shell", "svc", "power", "stayon", "false")
    adb.call("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    receipt["display"] = { "size" => adb.call("shell", "wm", "size"), "density" => adb.call("shell", "wm", "density") }
    receipt["status"] = "CONFIGURED_NOT_VERIFIED"
  end

  def main(argv)
    args = { package: PACKAGES.last, timeout: "120000", disable_tilt: false }
    options = OptionParser.new do |parser|
      parser.on("--adb FILE") { |s| args[:adb] = s }
      parser.on("--serial SERIAL") { |s| args[:serial] = s }
      parser.on("--locale LOCALE", AcceptanceModel.exact_choice(TAGS.keys)) { |s| args[:locale] = s }
      parser.on("--scale SCALE", AcceptanceModel.exact_choice(%w[1.0 1.24])) { |s| args[:scale] = s }
      parser.on("--package PACKAGE", AcceptanceModel.exact_choice(PACKAGES)) { |s| args[:package] = s }
      parser.on("--output FILE") { |s| args[:output] = Pathname(s) }
      parser.on("--screen-timeout-ms MS", AcceptanceModel.exact_choice(%w[15000 120000])) { |s| args[:timeout] = s }
      parser.on("--disable-tilt-to-wake") { args[:disable_tilt] = true }
    end
    unless options.parse(argv).empty? && %i[adb serial locale scale output].all? { |key| args[key] }
      abort options.to_s
    end
    abort "Only an explicitly selected emulator is permitted" unless args[:serial].start_with?("emulator-")
    output = args[:output]
    abort "Refusing to overwrite a previous setup receipt" if output.exist? || output.symlink?
    commands = []
    adb = lambda do |*parts|
      argv = [args[:adb], "-s", args[:serial], *parts]
      out = run(argv) do |stdout, stderr, code|
        commands << { "command" => argv, "stdout" => stdout, "stderr" => stderr, "exit_code" => code }
      end
      out.strip
    end
    output.dirname.mkpath
    receipt = { "requested_locale" => args[:locale], "requested_scale" => args[:scale].to_f,
                "package" => args[:package], "commands" => commands, "status" => "BLOCKED",
                "disable_tilt_to_wake" => args[:disable_tilt], "requested_screen_timeout_ms" => args[:timeout].to_i }
    output.open("wx") do |file|
      begin
        configure(adb, args, receipt)
      ensure
        file.puts JSON.pretty_generate(receipt)
      end
    end
    puts output
  end
end

ConfigureCell.main(ARGV) if $PROGRAM_NAME == __FILE__
