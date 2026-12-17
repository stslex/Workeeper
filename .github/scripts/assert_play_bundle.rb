# frozen_string_literal: true

require "digest"
require "json"
require "open3"
require "optparse"
require "rexml/document"
require "stringio"
require_relative "version_catalog"

module AssertPlayBundle
  extend self
  class GateError < StandardError; end

  ROOT = File.expand_path("../..", __dir__)
  ANDROID = "http://schemas.android.com/apk/res/android"
  PACKAGE = "io.github.stslex.workeeper"
  CAPABILITIES = { "phone" => "workeeper_phone_active_workout_v1", "wear" => "workeeper_watch_active_workout_v1" }.freeze
  CHECKS = (1..12).map { |i| "G#{i}" }.freeze
  ICON = "@mipmap/ic_launcher"

  class BundletoolReader
    def initialize(classpath)
      @classpath = classpath
    end

    def manifest(aab)
      dump("manifest", "--bundle", aab)
    end

    def resource(aab, name)
      dump("resources", "--bundle", aab, "--resource", name, "--values")
    end

    def dump(*args)
      jars = File.readlines(@classpath).map(&:strip).reject(&:empty?)
      raise GateError, "run ./gradlew :bundletoolClasspath first" if jars.empty? || !jars.all? { |jar| File.file?(jar) }
      java = ENV["JAVA_HOME"].to_s.empty? ? "java" : File.join(ENV["JAVA_HOME"], "bin/java")
      puts "bundletool #{jars.find { |jar| File.basename(jar).start_with?('bundletool-') }} #{args.join(' ')}"
      out, err, status = Open3.capture3(java, "-cp", jars.join(File::PATH_SEPARATOR),
                                      "com.android.tools.build.bundletool.BundleToolMain", "dump", *args)
      raise GateError, "bundletool exited #{status.exitstatus}: #{err.chars.last(2000).join}" unless status.success?
      out
    end
  end

  def read_toml_identity(path)
    name, code = VersionCatalog.read(path, "versionName", "versionCode")
    raise GateError, "invalid versionCode" unless code.match?(/\A\d+\z/)
    [name, code.to_i]
  rescue ArgumentError, SystemCallError => e
    raise GateError, "cannot read versionName/versionCode from #{path}: #{e.message}"
  end

  def expected_identity(role, name, code)
    role == "wear" ? [1_000_000 + code, "#{name}-wear"] : [code, name]
  end

  def verdict(pass, detail)
    [pass ? "PASS" : "FAIL", detail]
  end

  def attr(node, key)
    node&.attributes&.get_attribute_ns(ANDROID, key)&.value
  end

  def named(parent, tag, name)
    parent.get_elements(tag).select { |node| attr(node, "name") == name }
  end

  def check_listener(app, action, endpoint, applicable)
    action = "com.google.android.gms.wearable.#{action}"
    services = app ? app.get_elements("service") : []
    listeners = services.map do |service|
      filters = service.get_elements("intent-filter").select { |f| named(f, "action", action).any? }
      next if filters.empty?
      data = filters.map do |filter|
        attributes = Hash.new { |hash, key| hash[key] = [] }
        filter.get_elements("data").each do |node|
          node.attributes.each_attribute { |a| attributes[a.name] << a.value }
        end
        attributes
      end
      [service, data]
    end.compact
    service, data = listeners.first
    names = listeners.map { |node, _| attr(node, "name") }
    detail = "#{services.size} services, #{listeners.length} with #{action}: #{names.inspect}, filters #{data.inspect}"
    return ["N/A", detail] unless applicable
    valid = listeners.size == 1 && attr(service, "exported") == "true" &&
            [service, app].all? { |node| [nil, "true"].include?(attr(node, "enabled")) && attr(node, "permission").nil? } &&
            data == [{ "host" => ["*"], "scheme" => ["wear"], "path" => ["/workeeper/wear/v1/#{endpoint}"] }]
    verdict(valid, "#{detail}, exported=#{attr(service, 'exported').inspect} enabled=#{attr(service, 'enabled').inspect} " \
                   "permission=#{attr(service, 'permission').inspect} app enabled=#{attr(app, 'enabled').inspect} " \
                   "app permission=#{attr(app, 'permission').inspect}")
  end

  def check_manifest(root, role, code, name)
    raise GateError, "invalid manifest dump" unless root&.name == "manifest"
    app = root.elements["application"]
    package = root.attributes["package"]
    actual_code = attr(root, "versionCode")
    actual_name = attr(root, "versionName")
    watch = named(root, "uses-feature", "android.hardware.type.watch").map { |feature| attr(feature, "required") }
    standalone = named(root, "application/meta-data", "com.google.android.wearable.standalone").map { |m| attr(m, "value") }
    collection = named(root, "application/meta-data", "google_analytics_adid_collection_enabled").map { |m| attr(m, "value") }
    permissions = root.get_elements("uses-permission|uses-permission-sdk-23").map { |entry| attr(entry, "name") }
    ads = permissions & %w[com.google.android.gms.permission.AD_ID android.permission.ACCESS_ADSERVICES_AD_ID
                           android.permission.ACCESS_ADSERVICES_ATTRIBUTION]
    wear = role == "wear"
    {
      "G2" => verdict(package == PACKAGE, "package #{package.inspect}, expected #{PACKAGE}"),
      "G3" => verdict(actual_code.to_s.match?(/\A\d+\z/) && actual_code.to_i == code, "versionCode #{actual_code.inspect}, expected #{code}"),
      "G4" => verdict(actual_name == name, "versionName #{actual_name.inspect}, expected #{name}"),
      "G5" => verdict(wear ? watch.size == 1 && watch.first != "false" : watch.empty?, "watch required=#{watch.inspect}, role #{role}"),
      "G6" => wear ? verdict(standalone == ["false"], "standalone=#{standalone.inspect}") : ["N/A", "Wear only"],
      "G8" => verdict(ads.empty? && collection == ["false"], "ad permissions #{ads.inspect}, collection #{collection.inspect}"),
      "G10" => check_listener(app, "REQUEST_RECEIVED", "rpc", !wear),
      "G12" => check_listener(app, "MESSAGE_RECEIVED", "changed", wear)
    }
  end

  def parse_resource_dump(text, name)
    count = 0
    configs = []
    text.lines(chomp: true).each do |line|
      next if line.empty? || line.start_with?("Package '")
      if (header = line.match(/\A0x[0-9a-f]{8} - ([^\/\s]+\/\S+)\z/))
        raise GateError, "dump of #{name} printed #{header[1]}" unless header[1] == name
        count += 1
      elsif line.start_with?("\t") && count.positive?
        configs << line[1..]
      elsif configs.any?
        configs.last << "\n" << line
      else
        raise GateError, "unexpected dump of #{name}: #{line}"
      end
    end
    return nil if count.zero?
    raise GateError, "dump of #{name} printed it #{count} times" unless count == 1
    raise GateError, "no configurations for #{name}" if configs.empty?
    configs.map do |config|
      match = config.match(/\A(.*?) - \[([A-Z_]+)\] (.*)\z/m)
      raise GateError, "cannot parse #{config.inspect}" unless match
      [match[1].split("\n"), match[2], match[3]]
    end
  end

  def varint(io)
    value = 0
    10.times do |i|
      byte = io.readbyte
      value |= (byte & 127) << (7 * i)
      return value if byte < 128
    end
    raise GateError, "oversized protobuf varint"
  end

  # Only the length-delimited fields of Resources.proto's XmlNode, XmlElement and XmlAttribute are needed.
  def fields(data)
    io = StringIO.new(data.b)
    result = Hash.new { |hash, key| hash[key] = [] }
    until io.eof?
      key = varint(io)
      wire = key & 7
      if wire.zero?
        varint(io)
        next
      end
      size = wire == 2 ? varint(io) : { 1 => 8, 5 => 4 }.fetch(wire) { raise GateError, "unsupported wire type #{wire}" }
      raise GateError, "truncated protobuf" if size > io.size - io.pos
      value = io.read(size)
      result[key >> 3] << value if wire == 2
    end
    result
  rescue EOFError
    raise GateError, "truncated protobuf varint"
  end

  def adaptive_icon?(bytes)
    elements = fields(bytes)[1]
    raise GateError, "expected a single XML root" unless elements.size == 1
    root = fields(elements.first)
    filled = root[5].flat_map { |child| fields(child)[1] }.map do |element|
      layer = fields(element)
      drawable = layer[4].any? do |item|
        attribute = fields(item)
        attribute[1].last == ANDROID && attribute[2].last == "drawable"
      end
      layer[3].last if drawable || layer[5].any? { |node| fields(node)[1].any? }
    end
    root[3].last == "adaptive-icon" && (%w[background foreground] - filled).empty?
  end

  def unzip(*args)
    out, err, status = Open3.capture3({ "UNZIP" => nil, "UNZIPOPT" => nil }, "unzip", *args, binmode: true)
    raise GateError, "cannot read bundle: #{err}" unless status.success?
    out
  end

  def check_launcher_icon(app, dump, path, entries)
    launchers = app ? app.get_elements("activity|activity-alias").select do |entry|
      entry.get_elements("intent-filter").any? do |filter|
        named(filter, "action", "android.intent.action.MAIN").any? &&
          named(filter, "category", "android.intent.category.LAUNCHER").any?
      end
    end : []
    icons = launchers.flat_map { |entry| %w[icon roundIcon].map { |key| attr(entry, key) } }
    icons << attr(app, "roundIcon")
    files = Array(dump).select { |qualifiers, kind, _| qualifiers.include?("density: 65534") && kind == "FILE" }
    adaptive = files.map do |_, _, resource|
      entry = "base/#{resource}"
      unless entries.count(entry) == 1 && !entry.match?(/[*?\[]/)
        raise GateError, "resource table names #{resource}, which the bundle does not hold uniquely"
      end
      [resource, adaptive_icon?(unzip("-p", path, entry))]
    end
    valid = attr(app, "icon") == ICON && (icons.compact - [ICON]).empty? && adaptive.any? && adaptive.all?(&:last)
    verdict(valid, "application icon #{attr(app, 'icon').inspect}, overrides #{icons.inspect}, anydpi #{adaptive.inspect}")
  end

  def check_abi_parity(entries)
    libraries = entries.grep(%r{\A[^/]+/lib/[^/]+/[^/]+\.so\z}).uniq
    modules = libraries.group_by { |entry| entry.split("/").first }
    counts = modules.sort.map do |name, paths|
      by_abi = paths.group_by { |path| path.split("/")[2] }
      "#{name}: " + by_abi.sort.map { |abi, files| "#{abi}=#{files.size}" }.join(" ")
    end
    missing = libraries.grep(%r{/lib/armeabi-v7a/}).reject do |entry|
      libraries.include?(entry.sub("/lib/armeabi-v7a/", "/lib/arm64-v8a/"))
    end
    counts.unshift("#{libraries.size} native libraries in #{modules.size} modules")
    counts << "no arm64-v8a twin for #{missing.inspect}" unless missing.empty?
    verdict(missing.empty?, counts.join("; "))
  end

  def evaluate(pattern, role, toml, reader)
    code, name = expected_identity(role, *read_toml_identity(toml))
    matches = Dir.glob(pattern)
    path = File.expand_path(matches.first) if matches.size == 1
    unless path && File.file?(path) && File.size?(path)
      return CHECKS.to_h { |key| [key, key == "G1" ? ["FAIL", "expected one nonempty file: #{matches.inspect}"] : ["SKIP", "G1 failed"]] }
    end
    root = REXML::Document.new(reader.manifest(path)).root
    results = check_manifest(root, role, code, name)
    results["G1"] = ["PASS", "#{path} (#{File.size(path)} bytes, sha256 #{Digest::SHA256.file(path).hexdigest})"]
    entries = unzip("-Z1", path).lines(chomp: true)
    results["G7"] = check_abi_parity(entries)
    tables = entries.grep(%r{\A[^/]+/resources\.pb\z})
    raise GateError, "resource tables #{tables.inspect}, expected exactly ['base/resources.pb']" unless tables == ["base/resources.pb"]
    resource = ->(key) { parse_resource_dump(reader.resource(path, key), key) }
    raise GateError, "positive control string/app_name not found" unless resource.call("string/app_name")
    capabilities = resource.call("array/android_wear_capabilities")
    expected = [[["(default)"], "ARRAY", JSON.generate([CAPABILITIES.fetch(role)])]]
    results["G9"] = verdict(capabilities == expected, "capabilities #{capabilities.inspect}, expected #{expected.inspect}")
    results["G11"] = check_launcher_icon(root.elements["application"], resource.call("mipmap/ic_launcher"), path, entries)
    results
  rescue REXML::ParseException, SystemCallError => e
    raise GateError, e.message
  end

  def report(results)
    CHECKS.each { |key| puts format("%s %-4s %s", key, *results.fetch(key)) }
    failed = CHECKS.select { |key| %w[FAIL SKIP].include?(results[key].first) }
    ran = results.count { |_, (status, _)| status != "SKIP" }
    puts "RESULT #{failed.empty? ? 'PASS' : "FAIL #{failed.join(', ')}"} (#{ran}/12 checks ran on 1 bundle)"
    failed.empty? ? 0 : 1
  end

  def main(argv)
    toml = "#{ROOT}/gradle/libs.versions.toml"
    classpath = "#{ROOT}/build/bundletool/classpath.txt"
    aab = role = nil
    OptionParser.new do |opts|
      opts.on("--role ROLE", %w[phone wear]) { |s| role = s }
      opts.on("--aab FILE") { |s| aab = s }
      opts.on("--toml FILE") { |s| toml = s }
      opts.on("--bundletool-classpath FILE") { |s| classpath = s }
      opts.on("--self-test") do
        require_relative "release_self_test"
        return ReleaseSelfTest.assert_play_bundle(self)
      end
    end.parse!(argv)
    raise GateError, "expected --aab and --role" unless aab && role && argv.empty?
    report(evaluate(aab, role, toml, BundletoolReader.new(classpath)))
  rescue GateError, OptionParser::ParseError => e
    puts "GATE ERROR (exit 2): #{e.message}"
    2
  end
end

exit AssertPlayBundle.main(ARGV) if $PROGRAM_NAME == __FILE__
