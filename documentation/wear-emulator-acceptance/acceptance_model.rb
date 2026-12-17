# SPDX-License-Identifier: GPL-3.0-only
require "digest"
require "json"
require "set"

module AcceptanceModel
  extend self

  class InvalidEvidence < StandardError; end
  class ObservedFailure < StandardError; end

  APIS = [30, 36].freeze
  FIXTURES = %w[
    active_boundary weightless field_error weight_error command_in_flight
    unset_weight anonymous_exercise anonymous_complete refresh_required
    disconnected no_sets unsupported payload_too_large complete retryable
    protocol_mismatch no_session loading
  ].freeze
  NOTIFICATION_ID = 35_501
  UPTIME_PRECISION_MS = 10
  DEADLINE_EXTRA = "io.github.stslex.workeeper.ongoing.stop_at_elapsed_ms"
  ACTIVITY_CLASS = "io.github.stslex.workeeper.wear.MainActivity"
  ACCEPTANCE_PACKAGE = "io.github.stslex.workeeper.wear.acceptance"
  ASSERTION_TYPES = %w[
    AssertionError java.lang.AssertionError junit.framework.AssertionFailedError
    org.opentest4j.AssertionFailedError junit.framework.ComparisonFailure
    org.junit.ComparisonFailure org.junit.internal.ArrayComparisonFailure
  ].freeze

  Cell = Struct.new(:api, :dp, :locale, :font) do
    def id
      "api#{api}-#{dp}-#{locale}-#{font}"
    end
  end
  Observation = Struct.new(:boot, :before_ms, :after_ms, :key, :pid, :birth)

  # OptionParser accepts unique prefixes for array choices. Device actions require an explicit choice.
  def self.exact_choice(values)
    /\A#{Regexp.union(values)}\z/
  end

  def matrix
    APIS.product([192, 240], %w[en ru], %w[1.00 1.24]).map { |parts| Cell.new(*parts).freeze }
  end

  def cell_by_id(value)
    matches = matrix.select { |cell| cell.id == value }
    raise InvalidEvidence, "Unknown matrix cell: #{value}" unless matches.size == 1

    matches.first
  end

  def expected_inventory
    rows = matrix.to_h { |cell| ["ui/#{cell.id}", { "kind" => "ui" }.merge(cell.to_h.transform_keys(&:to_s))] }
    APIS.product(%w[retention death-fresh death-disconnect], [1, 2, 3]).each do |api, scenario, repetition|
      rows["lifecycle/api#{api}/#{scenario}/#{repetition}"] = {
        "kind" => "lifecycle", "api" => api, "scenario" => scenario, "repetition" => repetition
      }
    end
    APIS.product(%w[reps weight]).each do |api, editor|
      rows["ambient-expiry/api#{api}/#{editor}"] = {
        "kind" => "ambient_expiry", "api" => api, "editor" => editor, "dp" => 192, "locale" => "ru", "font" => "1.24"
      }
    end
    matrix.each do |cell|
      rows["manual/visual/#{cell.id}"] = { "kind" => "manual", "api" => cell.api, "subject" => "visual" }
    end
    subjects = %w[system-tile notification-denial-restoration ongoing-return release-boundary
                  store-debug-parity process-death-restoration inactivity-baseline disconnect-terminal ambient-capabilities]
    APIS.product(subjects).each do |api, subject|
      rows["manual/api#{api}/#{subject}"] = { "kind" => "manual", "api" => api, "subject" => subject }
    end
    rows
  end

  def sha256(path)
    Digest::SHA256.file(path.to_s).hexdigest
  end

  # Older JSON parsers ignore allow_duplicate_key. They do call the object's writer once per key.
  class UniqueFields < Hash
    def []=(key, value)
      raise InvalidEvidence, "Duplicate JSON key: #{key}" if key?(key)

      super
    end
  end

  def strict_json(text)
    text = text.dup.force_encoding(Encoding::UTF_8)
    raise InvalidEvidence, "Invalid JSON encoding" unless text.valid_encoding?
    # Some bundled JSON parsers accept comments and silently drop unknown escape prefixes.
    outside = text.gsub(/"(?:[^"\\\x00-\x1f]++|\\(?:["\\\/bfnrt]|u[0-9A-Fa-f]{4}))*"/, "")
    raise InvalidEvidence, "Invalid JSON string or comment" if outside.match?(/["\\\/]/)

    value = JSON.parse(text, object_class: UniqueFields, allow_duplicate_key: false)
    raise InvalidEvidence, "Expected a JSON object" unless value.is_a?(Hash)

    value
  rescue JSON::ParserError, TypeError => e
    raise InvalidEvidence, "Invalid JSON: #{e.message}"
  end

  def no_shell_error(text)
    if text.match?(/^\s*(?:error[: ]|exception|securityexception|permission denial|unknown command|can't find service|\/system\/bin\/sh:)/i)
      raise InvalidEvidence, "Shell returned an error instead of an observation"
    end
  end

  def uptime_ms(text)
    pair = /\A\s*(\d+)\.(\d{2})\s+\d+\.\d{2}\s*\z/.match(text)
    raise InvalidEvidence, "Malformed /proc/uptime, expected two centisecond fields" unless pair

    pair[1].to_i * 1000 + pair[2].to_i * 10
  end

  def boot_id(text)
    value = text.strip
    unless value.match?(/\A[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\z/)
      raise InvalidEvidence, "Missing or invalid kernel boot ID"
    end
    value
  end

  def process_birth(text, expected_pid)
    # The comm field can itself contain parentheses.
    stat = /\A(\d+) \(.*\) (.+)\z/.match(text.strip)
    raise InvalidEvidence, "PID/stat identity mismatch" unless stat && stat[1].to_i == expected_pid

    fields = stat[2].split
    raise InvalidEvidence, "Missing /proc/PID/stat starttime" unless fields[19]&.match?(/\A\d+\z/)

    fields[19].to_i
  end

  def notification_key(text, package, user)
    no_shell_error(text)
    matches = []
    text.each_line do |line|
      next if line.strip.empty?

      fields = line.strip.split("|", -1)
      unless fields.size >= 5 && (fields[0].match?(/\A\d+\z/) || fields[0] == "-1") &&
             fields[2].match?(/\A-?\d+\z/) && fields[4].match?(/\A\d+\z/)
        raise InvalidEvidence, "Malformed notification list record"
      end
      if fields[1] == package && fields[0].to_i == user && fields[2].to_i == NOTIFICATION_ID && fields[3] == "null"
        matches << line.strip
      end
    end
    raise InvalidEvidence, "Multiple matching notification keys" if matches.size > 1

    matches.first
  end

  def notification_deadline(text, key)
    no_shell_error(text)
    unless text.match?(/^NotificationRecord\([^\r\n]*\bkey=#{Regexp.escape(key)}(?:\s|\)|: Notification\()/)
      raise InvalidEvidence, "Notification dump does not identify the selected key"
    end
    matches = text.scan(/^\s*#{Regexp.escape(DEADLINE_EXTRA)}\s*=\s*(?:Long\s*\((\d+)\)|(\d+))\s*$/)
    raise InvalidEvidence, "Missing, duplicate, or malformed absolute notification deadline" unless matches.size == 1

    deadline = matches.first.compact.first.to_i
    raise InvalidEvidence, "Non-positive notification deadline" unless deadline.positive?

    deadline
  end

  def validate_observation(current, previous = nil)
    boot_id(current.boot)
    if current.before_ms.negative? || current.after_ms < current.before_ms
      raise InvalidEvidence, "Reversed elapsed-time bracket"
    end
    raise InvalidEvidence, "Incomplete process identity" if current.pid.nil? != current.birth.nil?
    return unless previous

    raise InvalidEvidence, "Device rebooted during the observation" if previous.boot != current.boot
    raise InvalidEvidence, "Stale/reversed observation time" if current.before_ms < previous.after_ms
  end

  def validate_retention_progress(current, previous, next_refresh_ms)
    validate_observation(current, previous)
    if current.before_ms - previous.before_ms > 500
      raise InvalidEvidence, "Retention observation polling gap exceeded 500 ms"
    end
    if current.after_ms - current.before_ms > 500
      raise InvalidEvidence, "Retention observation command exceeded the 500 ms resolution budget"
    end
    if current.after_ms - next_refresh_ms > 2000
      raise InvalidEvidence, "Synthetic refresh missed its 60-second schedule by more than 2 seconds"
    end
  end

  def validate_elapsed_calibration(config, before_ms, after_ms)
    value = config["elapsedRealtimeMs"]
    unless value.is_a?(Integer) && before_ms <= after_ms && value >= before_ms && value < after_ms + 10
      raise InvalidEvidence, "SystemClock.elapsedRealtime did not match the external boot-time bracket"
    end
  end

  def resumed_activities(text)
    no_shell_error(text)
    raise InvalidEvidence, "Missing ActivityManager observation header" unless text.include?("ACTIVITY MANAGER ACTIVITIES")

    text.scan(/^\s*(?:mResumedActivity|topResumedActivity)\s*[:=]\s*ActivityRecord\{([^\r\n]+)\}/).flatten
  end

  def component(value)
    parts = %r{\A([A-Za-z_][\w.]*)/([\w.$]+)\z}.match(value)
    raise InvalidEvidence, "Malformed resolved HOME component" unless parts

    owner, activity = parts.captures
    owner + "/" + (activity.start_with?(".") ? owner + activity : activity)
  end

  def activity_identity(record)
    match = /(?:\A|\s)u(\d+)\s+([^\s}]+)/.match(record)
    raise InvalidEvidence, "Activity record lacks user/component identity" unless match

    [match[1].to_i, component(match[2])]
  end

  def background_activity_state(text, package, user, home_component)
    home_lines = home_component.strip.lines(chomp: true)
    metadata = /\Apriority=-?\d+ preferredOrder=-?\d+ match=0x[0-9a-fA-F]+ specificIndex=-?\d+ isDefault=(?:true|false)\z/
    home_lines.shift if home_lines.size == 2 && home_lines.first.match?(metadata)
    raise InvalidEvidence, "Missing or ambiguous resolved HOME component" unless home_lines.size == 1

    home = component(home_lines.first)
    resumed = resumed_activities(text).map { |record| activity_identity(record) }
    if !resumed.include?([user, home]) || resumed.any? { |uid, name| uid == user && name.start_with?(package + "/") }
      raise InvalidEvidence, "HOME is not resumed or target Activity is still resumed"
    end
    targets = []
    lines = text.lines(chomp: true)
    lines.each_with_index do |line, index|
      heading = /\A(\s*)\*?\s*Hist\s+#\d+:\s+ActivityRecord\{([^\r\n]+)\}\s*\z/.match(line)
      next unless heading

      uid, activity = activity_identity(heading[2])
      next unless uid == user && activity.start_with?(package + "/")

      details = lines.drop(index + 1).take_while do |detail|
        detail.strip.empty? || detail[/\A\s*/].length > heading[1].length
      end
      block = details.join("\n")
      unless block.scan(/^\s*state=(\w+)(?:\s|$)/).flatten == ["STOPPED"]
        raise InvalidEvidence, "Target Activity has not reached STOPPED"
      end
      %w[mVisibleRequested mVisible].each do |flag|
        unless block.scan(/\b#{flag}=(true|false)\b/).flatten == ["false"]
          raise InvalidEvidence, "Target Activity visibility is not conclusively false"
        end
      end
      targets << activity
    end
    raise InvalidEvidence, "Target Activity record missing after HOME" if targets.empty?

    { "home_component" => home, "resumed" => resumed, "stopped_nonvisible_targets" => targets }
  end

  def validate_background_continuity(previous, current, previous_deadline, current_deadline)
    validate_observation(current, previous)
    if current.pid.nil? || current.key.nil? || current.values_at(4, 5, 3) != previous.values_at(4, 5, 3)
      raise InvalidEvidence, "Process or notification changed while moving to HOME"
    end
    if current_deadline != previous_deadline || current.after_ms >= current_deadline
      raise InvalidEvidence, "Notification deadline changed or expired while moving to HOME"
    end
  end

  def validate_ui_receipt(receipt, config, cell, token, fixture, method)
    validate_config(config, cell)
    static = %w[weight_error retryable protocol_mismatch loading].include?(fixture)
    source = static ? "STATIC_PREVIEW" : "SYNTHETIC_RUNTIME"
    if receipt["schema"] != 1 || receipt["acceptanceCellId"] != token ||
       receipt["status"] != "PASS" || receipt["fixture"] != fixture || receipt["method"] != method ||
       receipt["hostType"] != "real-MainActivity" || receipt["configuration"] != config ||
       receipt["sourceClassification"] != source
      raise InvalidEvidence, "Missing, stale or misclassified instrumented receipt"
    end
    times = receipt.values_at("startedAtEpochMs", "finishedAtEpochMs")
    unless times.all? { |value| value.is_a?(Integer) && value.positive? } && times.last >= times.first
      raise InvalidEvidence, "Invalid instrumented receipt timing"
    end
    files = receipt["artifacts"]
    unless files.is_a?(Array) && !files.empty? && files.uniq == files &&
           files.all? { |name| name.is_a?(String) && name.match?(/\A[A-Za-z0-9_.-]+\z/) && !%w[. ..].include?(name) }
      raise InvalidEvidence, "Missing or unsafe instrumented artifact inventory"
    end
  end

  def removal_result(samples, deadline_ms, tolerance_ms = 5000)
    if samples.size < 2 || samples.first.key.nil?
      raise InvalidEvidence, "Removal trial needs an observed present notification"
    end
    previous = nil
    samples.each do |sample|
      validate_observation(sample, previous)
      if sample.after_ms - sample.before_ms > 500
        raise InvalidEvidence, "Observation command exceeded the 500 ms resolution budget"
      end
      if previous && sample.before_ms - previous.before_ms > 500
        raise InvalidEvidence, "Observation polling gap exceeded 500 ms"
      end
      raise InvalidEvidence, "Target process survived or restarted" unless sample.pid.nil?
      raise InvalidEvidence, "Notification identity changed" if sample.key && sample.key != samples.first.key

      if sample.key.nil?
        absent_upper_ms = sample.after_ms + UPTIME_PRECISION_MS
        if absent_upper_ms <= deadline_ms
          raise ObservedFailure, "Notification disappeared before its persisted deadline"
        end
        if absent_upper_ms > deadline_ms + tolerance_ms
          raise InvalidEvidence, "Removal interval straddles or exceeds the declared watchdog"
        end
        return { "last_present" => previous.to_h.transform_keys(&:to_s), "first_absent" => sample.to_h.transform_keys(&:to_s),
                 "removal_interval_ms" => [previous.before_ms, absent_upper_ms], "deadline_ms" => deadline_ms,
                 "tolerance_ms" => tolerance_ms, "clock_precision_ms" => UPTIME_PRECISION_MS }
      end
      previous = sample
    end
    if samples.last.before_ms >= deadline_ms + tolerance_ms
      raise ObservedFailure, "Notification still present at deadline + 5 seconds"
    end
    raise InvalidEvidence, "Observation stopped before its watchdog or before removal"
  end

  def instrumentation_results(text, expected)
    fields = {}
    started = Set.new
    finished = {}
    final_codes = []
    text.each_line(chomp: true) do |line|
      case line
      when /\AINSTRUMENTATION_STATUS: ([^=]+)=(.*)\z/
        fields[Regexp.last_match(1)] = Regexp.last_match(2)
      when /\AINSTRUMENTATION_STATUS_CODE: (.*)\z/
        code = Integer(Regexp.last_match(1), 10)
        identity = fields.values_at("class", "test")
        raise InvalidEvidence, "Unexpected test identity: #{identity}" unless expected.include?(identity)

        if code == 1
          raise InvalidEvidence, "Duplicate test start: #{identity}" unless started.add?(identity)
        else
          unless started.include?(identity) && !finished.key?(identity)
            raise InvalidEvidence, "Unpaired or duplicate test completion: #{identity}"
          end
          finished[identity] = { "class" => identity[0], "method" => identity[1], "code" => code,
                                 "stack" => fields.fetch("stack", "") }
        end
        fields = {}
      when /\AINSTRUMENTATION_CODE: (.*)\z/
        final_codes << Integer(Regexp.last_match(1), 10)
      end
    end
    if final_codes != [-1] || finished.keys.to_set != expected || started != expected
      raise InvalidEvidence, "Missing or incomplete instrumentation identities or final result"
    end
    if finished.values.any? { |row| [-3, -4].include?(row["code"]) }
      raise InvalidEvidence, "Skipped or assumption-failed test is not acceptance"
    end
    finished.each_value do |row|
      unless [0, -2].include?(row["code"])
        raise InvalidEvidence, "Instrumentation execution failed or reported an unsupported status"
      end
      next unless row["code"] == -2

      failure_type = row["stack"].strip.partition(":").first.strip
      unless ASSERTION_TYPES.include?(failure_type)
        raise InvalidEvidence, "Instrumentation failure lacks a top-level assertion or comparison failure"
      end
    end
    if finished.values.any? { |row| row["code"] != 0 }
      raise ObservedFailure, "Named instrumentation test failed"
    end
    finished.values
  rescue ArgumentError => e
    raise InvalidEvidence, "Invalid instrumentation status code: #{e.message}"
  end

  def validate_passive_timeout(config)
    value = config["screenOffTimeoutMs"]
    unless value.is_a?(Integer) && value == 15_000
      raise InvalidEvidence, "Passive lifecycle trials require the measured 15000 ms screen timeout"
    end
  end

  def validate_config(config, cell)
    required = { "api" => cell.api, "screenWidthDp" => cell.dp, "screenHeightDp" => cell.dp,
                 "locale" => cell.locale, "isScreenRound" => true }
    required.each do |key, expected|
      if config[key] != expected
        raise InvalidEvidence, "Actual configuration #{key}=#{config[key].inspect}, expected #{expected.inspect}"
      end
    end
    scale = config.fetch("fontScale").to_s.strip
    unless scale.match?(/\A[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d{1,3})?\z/)
      raise InvalidEvidence, "Missing or malformed actual fontScale"
    end
    if (Rational(scale) - Rational(cell.font)).abs > Rational("0.005")
      raise InvalidEvidence, "Actual fontScale differs from matrix cell"
    end
  rescue KeyError, ArgumentError, ZeroDivisionError
    raise InvalidEvidence, "Missing or malformed actual fontScale"
  end

  def inventory_result(receipts)
    expected = expected_inventory
    unexpected = receipts.keys - expected.keys
    raise InvalidEvidence, "Unexpected case IDs: #{unexpected}" unless unexpected.empty?

    missing = (expected.keys - receipts.keys).sort
    counts = %w[BLOCKED FAIL N/A PASS].to_h { |status| [status, 0] }
    receipts.each do |case_id, row|
      status = row["status"]
      raise InvalidEvidence, "Unknown verdict: #{case_id}" unless counts.key?(status)
      raise InvalidEvidence, "N/A cannot replace required row: #{case_id}" if status == "N/A"

      counts[status] += 1
    end
    status = if counts["FAIL"].positive?
               "FAIL"
             elsif !missing.empty? || counts["BLOCKED"].positive?
               "BLOCKED"
             else
               "PASS"
             end
    { "status" => status, "expected" => expected.size, "recorded" => receipts.size,
      "counts" => counts, "missing" => missing, "complete" => missing.empty? }
  end
end

# Read both pipes concurrently. A stuck ADB client must leave a blocked case and no child process.
module WearCommand
  def self.capture(argv, timeout)
    require "open3"
    Open3.popen3(*argv) do |stdin, stdout, stderr, child|
      stdin.close
      readers = [stdout, stderr].map { |io| Thread.new { io.binmode.read } }
      unless child.join(timeout)
        begin
          Process.kill("KILL", child.pid)
        rescue Errno::ESRCH
          # Exit raced the timeout.
        end
        child.join
        return [readers.first.value, readers.last.value, nil]
      end
      [readers.first.value, readers.last.value, child.value]
    end
  end
end
