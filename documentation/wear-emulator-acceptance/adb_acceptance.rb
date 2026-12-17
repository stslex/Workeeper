#!/usr/bin/env ruby
# SPDX-License-Identifier: GPL-3.0-only
# Runs serial observations on an already provisioned Wear AVD.
require "open3"
require "optparse"
require "pathname"
require "rubygems/package"
require "securerandom"
require "shellwords"
require "stringio"
require "time"
require "zlib"
require_relative "acceptance_model"

module AdbAcceptance
  include AcceptanceModel
  extend self

  ROOT = Pathname(__dir__).realpath.parent.parent
  RECEIVER = "io.github.stslex.workeeper.wear.runtime.AcceptanceScenarioReceiver"
  RECEIVER_ACTION = "io.github.stslex.workeeper.wear.ACCEPTANCE_SCENARIO"
  UI_METHOD = "#{ACCEPTANCE_PACKAGE}.WearActivityAcceptanceTest#fixtureRendersThroughRealActivity"
  ROTARY_METHOD = "#{ACCEPTANCE_PACKAGE}.WearActivityAcceptanceTest#rotaryEditorsAndPressUseRealActivity"
  AMBIENT_METHOD = "#{ACCEPTANCE_PACKAGE}.WearAmbientDeviceAcceptanceTest#systemSleepWakePreservesEligibleSurface"
  UI_INVOCATIONS = (FIXTURES.map { |fixture| "fixture:#{fixture}" } + %w[rotary ambient:none ambient:reps ambient:weight]).freeze
  RETENTION_SECONDS = 600
  REFRESH_SECONDS = 60
  POLL_SECONDS = 0.25
  WATCHDOG_MS = 5000

  def utc
    Time.now.utc.iso8601(6)
  end

  def monotonic
    Process.clock_gettime(Process::CLOCK_MONOTONIC)
  end

  def write_json(path, value)
    temporary = Pathname("#{path}.tmp")
    temporary.open("wx") { |file| file.puts JSON.pretty_generate(value) }
    temporary.rename(path)
  rescue Errno::EEXIST
    raise InvalidEvidence, "Refusing an existing JSON temporary path"
  end

  def local_git(*args)
    output, status = Open3.capture2("git", "-C", ROOT.to_s, *args)
    raise InvalidEvidence, "Cannot read source identity: #{args.inspect}" unless status.success?
    output
  end

  def source_identity
    paths = local_git("ls-files", "--cached", "--others", "--exclude-standard", "-z").split("\0")
    files = paths.uniq.sort.to_h do |relative|
      path = ROOT / relative
      hash = if path.symlink?
               Digest::SHA256.hexdigest(path.readlink.to_s)
             elsif path.file?
               sha256(path)
             else
               "MISSING"
             end
      [relative, hash]
    end
    { "head" => local_git("rev-parse", "HEAD").strip,
      "branch" => local_git("branch", "--show-current").strip, "files" => files }
  end

  def require_local_path(directory, path)
    relative = path.relative_path_from(directory)
    if relative.each_filename.include?("..") || path.each_filename.include?("..")
      raise InvalidEvidence, "Evidence path is outside its declared directory"
    end
    current = directory
    [".", *relative.each_filename].each do |part|
      current = current / part
      raise InvalidEvidence, "Evidence paths cannot contain symbolic links" if current.symlink?
    end
  rescue ArgumentError
    raise InvalidEvidence, "Evidence path is outside its declared directory"
  end

  def create_case_directory(cohort, case_id)
    destination = cohort / "cases" / case_id
    require_local_path(cohort, destination)
    destination.dirname.mkpath
    destination.mkdir
    destination
  end

  def create_manual_staging_directory(cohort, case_id)
    staging = cohort / "manual-attempts" / "#{case_id.gsub('/', '--')}-#{SecureRandom.hex(16)}"
    require_local_path(cohort, staging)
    staging.dirname.mkpath
    staging.mkdir
    staging
  end

  def publish_manual_directory(cohort, case_id, staging)
    destination = cohort / "cases" / case_id
    require_local_path(cohort, destination)
    destination.dirname.mkpath
    # rename can replace an empty directory. An incomplete case must stay immutable too.
    raise Errno::EEXIST, destination.to_s if destination.exist?
    staging.rename(destination)
  end

  def artifact_inventory(directory)
    require_local_path(directory, directory)
    files = directory.glob("**/*", File::FNM_DOTMATCH).sort
    files.each { |path| require_local_path(directory, path) }
    files.select { |path| path.file? && path != directory / "receipt.json" }.to_h do |path|
      [path.relative_path_from(directory).to_s, { "sha256" => sha256(path), "bytes" => path.size }]
    end
  end

  class Adb
    include AcceptanceModel
    attr_reader :directory

    def initialize(serial, directory, executable = "adb")
      raise InvalidEvidence, "Invalid explicit ADB serial" unless serial.match?(/\A[A-Za-z0-9_.:-]+\z/)
      @prefix = [executable, "-s", serial]
      @directory = directory
      @count = 0
    end

    def command(arguments, timeout: 30, binary: false, allowed_codes: [0])
      @count += 1
      stem = format("command-%05d", @count)
      began = AdbAcceptance.utc
      start = AdbAcceptance.monotonic
      argv = @prefix + arguments
      out, err, status = WearCommand.capture(argv, timeout)
      code = status&.exitstatus
      (directory / "#{stem}.stdout").binwrite(out)
      (directory / "#{stem}.stderr").binwrite(err)
      record = { "argv" => argv, "started_at" => began, "finished_at" => AdbAcceptance.utc,
                 "duration_seconds" => AdbAcceptance.monotonic - start, "exit_code" => code,
                 "stdout" => "#{stem}.stdout", "stderr" => "#{stem}.stderr" }
      (directory / "commands.jsonl").open("a") { |file| file.puts JSON.generate(record) }
      raise InvalidEvidence, "ADB command #{stem} failed/timed out (exit=#{code.inspect})" unless allowed_codes.include?(code)
      return out if binary
      raise InvalidEvidence, "Non-UTF8 command result: #{stem}" unless out.force_encoding("UTF-8").valid_encoding?
      out
    end

    def shell(*args, **kwargs)
      command(["shell", Shellwords.join(args)], **kwargs)
    end

    def script(script, **kwargs)
      shell("sh", "-c", script, **kwargs)
    end

    def screenshot(name)
      data = command(["exec-out", "screencap", "-p"], binary: true)
      raise InvalidEvidence, "screencap did not return PNG" unless data.start_with?("\x89PNG\r\n\x1a\n".b)
      (directory / name).binwrite(data)
    end
  end

  def validate_plan(directory)
    require_local_path(directory, directory / "plan.json")
    plan = strict_json((directory / "plan.json").read)
    unless plan["schema"] == 1 && plan["expected"] == expected_inventory
      raise InvalidEvidence, "Plan inventory/schema differs from this runner"
    end
    raise InvalidEvidence, "Checkout/source/test/tool bytes changed since plan creation" unless plan["source"] == source_identity
    plan
  end

  def verify_installed(adb, plan, package, test_apk:)
    artifacts = { "apk" => package }
    artifacts["test_apk"] = plan["test_package"] if test_apk
    artifacts.each do |key, installed_package|
      paths = adb.shell("pm", "path", installed_package).scan(/^package:(\/[^\r\n]+)$/).flatten
      raise InvalidEvidence, "Expected one pinned base APK for #{installed_package}" unless paths.size == 1
      digest = adb.shell("sha256sum", paths.first)
      match = /\A([a-f0-9]{64})\s+#{Regexp.escape(paths.first)}\s*\z/.match(digest)
      raise InvalidEvidence, "Installed #{key} differs from pinned artifact" unless match && match[1] == plan[key]["sha256"]
    end
  end

  def preflight(adb, plan, api, test_apk:)
    raise InvalidEvidence, "ADB target is not ready" unless adb.command(["get-state"]).strip == "device"
    unless adb.shell("getprop", "ro.kernel.qemu").strip == "1"
      raise InvalidEvidence, "This acceptance runner is restricted to an emulator"
    end
    unless adb.shell("getprop", "ro.build.version.sdk").strip == api.to_s
      raise InvalidEvidence, "Wrong Android API for selected row"
    end
    raise InvalidEvidence, "Wrong Android user" unless adb.shell("am", "get-current-user").strip == plan["user"].to_s

    [%w[getprop ro.build.fingerprint], %w[wm size], %w[wm density], %w[getprop persist.sys.locale],
     %w[settings get system font_scale], %w[dumpsys power], ["dumpsys", "package", plan["package"]]].each { |cmd| adb.shell(*cmd) }
    verify_installed(adb, plan, plan["package"], test_apk: test_apk)
  end

  def fresh_setup(adb, plan, api, locale)
    # No reset is allowed inside a measured interval.
    user = plan["user"].to_s
    package = plan["package"]
    result = adb.shell("pm", "clear", "--user", user, package)
    raise InvalidEvidence, "Could not establish a fresh independent scenario" unless result.strip == "Success"
    return if api < 33

    adb.shell("cmd", "locale", "set-app-locales", package, "--user", user, "--locales", locale == "ru" ? "ru-RU" : "en-US")
    adb.shell("pm", "grant", "--user", user, package, "android.permission.POST_NOTIFICATIONS")
    adb.shell("cmd", "locale", "get-app-locales", package, "--user", user)
  end

  # TarReader trims spaces from member names and skips header checksum validation.
  def artifact_name(header)
    raise InvalidEvidence, "Truncated artifact header" unless header.bytesize == 512
    expected = Integer(header.byteslice(148, 8).delete_suffix("\0").strip, 8)
    header[148, 8] = " " * 8
    raise InvalidEvidence, "Invalid artifact header checksum" unless header.bytes.sum == expected
    name = header.byteslice(0, 100).partition("\0").first
    prefix = header.byteslice(345, 155).partition("\0").first
    prefix.empty? ? name : "#{prefix}/#{name}"
  end

  def extract_artifacts(data, directory)
    stream = StringIO.new(data)
    stream = Zlib::GzipReader.new(stream) if data.start_with?("\x1f\x8b".b)
    total_size = 0
    names = Set.new
    while (header = stream.read(512))
      break if header == "\0" * 512
      name = artifact_name(header)
      member = Gem::Package::TarHeader.from(StringIO.new(header))
      next if member.typeflag == "5" && member.size.zero? && [".", "./"].include?(name)
      total_size += member.size
      raise InvalidEvidence, "Unbounded instrumented artifact archive" if total_size > 64 * 1024 * 1024
      if member.typeflag != "0" || name.empty? || name.start_with?("/") || name.split("/").include?("..")
        raise InvalidEvidence, "Unsafe/non-file artifact archive member"
      end
      target = directory / name
      require_local_path(directory, target)
      raise InvalidEvidence, "Duplicate artifact archive member" unless names.add?(target.cleanpath)
      target.dirname.mkpath
      content = stream.read(member.size)
      raise InvalidEvidence, "Truncated artifact archive member" unless content&.bytesize == member.size
      target.open("wbx") { |file| file.write(content) }
      stream.read(-member.size % 512)
    end
    raise InvalidEvidence, "Empty artifact archive" if names.empty?
  rescue Gem::Package::Error, SystemCallError, IOError, ArgumentError, Zlib::Error => e
    raise InvalidEvidence, "Cannot read instrumented artifacts: #{e.message}"
  end

  def run_instrumentation(adb, plan, cell, method, fixture, editor = nil, expire_authority = false)
    fresh_setup(adb, plan, cell.api, cell.locale)
    token = "#{cell.id}-#{fixture}-#{editor || method.split('#').last}-#{SecureRandom.hex(16)}"
    arguments = { "class" => method, "acceptanceCellId" => token, "fixture" => fixture,
                  "expectedDp" => cell.dp.to_s, "expectedLocale" => cell.locale,
                  "expectedFontScale" => cell.font, "expectedApi" => cell.api.to_s }
    if editor
      arguments.merge!("editor" => editor, "ambientWaitMs" => "15000", "wakeTimeoutMs" => "15000",
                       "expireAuthority" => expire_authority.to_s)
    end
    command = %w[am instrument -w -r] + arguments.flat_map { |key, value| ["-e", key, value] } + [plan["instrumentation"]]
    clock_before = uptime_ms(adb.shell("cat", "/proc/uptime"))
    result = adb.shell(*command, timeout: expire_authority ? 210 : 180)
    clock_after = uptime_ms(adb.shell("cat", "/proc/uptime"))
    begin
      identities = instrumentation_results(result, Set[method.split("#")])
    rescue InvalidEvidence, ObservedFailure => e
      test_error = e
    end
    folder = "/sdcard/Android/data/#{plan['package']}/files/wear-acceptance/#{token}"
    artifacts = adb.directory / token
    artifacts.mkdir
    begin
      raw = adb.command(["exec-out", "tar", "-C", folder, "-cf", "-", "."], binary: true)
      extract_artifacts(raw, artifacts)
    rescue InvalidEvidence => e
      raise(test_error || e)
    end
    raise test_error if test_error

    config = strict_json((artifacts / "config.json").read)
    receipt = strict_json((artifacts / "receipt.json").read)
    validate_ui_receipt(receipt, config, cell, token, fixture, method.split("#").last)
    validate_elapsed_calibration(config, clock_before, clock_after)
    if method != UI_METHOD && receipt["sourceClassification"] != "SYNTHETIC_RUNTIME"
      raise InvalidEvidence, "A static preview cannot prove runtime interaction"
    end
    labels = if editor
               %w[before-sleep system-ambient after-wake]
             elsif method == ROTARY_METHOD
               %w[reps-upper weight-upper weight-unset expired rotary-retryable rotary-complete submitted]
             else
               %w[first-view]
             end
    labels.product(%w[.png -system.png -merged.txt -unmerged.txt -bounds.json]).each do |label, suffix|
      name = label + suffix
      path = artifacts / name
      unless receipt["artifacts"].include?(name) && path.file? && path.size.positive?
        raise InvalidEvidence, "Missing instrumented evidence: #{name}"
      end
    end
    if editor && receipt["expireAuthority"] != expire_authority
      raise InvalidEvidence, "Ambient receipt does not identify the requested expiry scenario"
    end
    { "invocation" => token, "fixture" => fixture, "editor" => editor, "tests" => identities,
      "expire_authority" => expire_authority,
      "elapsed_calibration" => { "before_ms" => clock_before, "after_ms" => clock_after,
                                 "observed_ms" => config["elapsedRealtimeMs"] },
      "artifacts" => artifacts.relative_path_from(adb.directory).to_s, "receipt" => receipt }
  end

  def run_cell(adb, plan, cell, selected = nil)
    preflight(adb, plan, cell.api, test_apk: true)
    invocations = []
    selected ||= UI_INVOCATIONS
    unless selected.uniq == selected && (selected - UI_INVOCATIONS).empty?
      raise InvalidEvidence, "Duplicate or unknown UI invocation selection"
    end
    UI_INVOCATIONS.each do |selection|
      next unless selected.include?(selection)
      began = utc
      begin
        result = if selection.start_with?("fixture:")
                   run_instrumentation(adb, plan, cell, UI_METHOD, selection.split(":", 2).last)
                 elsif selection == "rotary"
                   run_instrumentation(adb, plan, cell, ROTARY_METHOD, "active_boundary")
                 else
                   run_instrumentation(adb, plan, cell, AMBIENT_METHOD, "active_boundary", selection.split(":", 2).last)
                 end
        verify_installed(adb, plan, plan["package"], test_apk: true)
        row = { "selection" => selection, "status" => "PASS", "detail" => result }
      rescue ObservedFailure => e
        row = { "selection" => selection, "status" => "FAIL", "reason" => e.message }
      rescue InvalidEvidence, SystemCallError, IOError, ArgumentError => e
        row = { "selection" => selection, "status" => "BLOCKED", "reason" => e.message }
      end
      invocations << row.merge("started_at" => began, "finished_at" => utc)
      write_json(adb.directory / "invocations.json", "invocations" => invocations, "expected" => selected)
    end
    { "cell" => cell.to_h.transform_keys(&:to_s), "invocations" => invocations, "selected" => selected,
      "expected" => UI_INVOCATIONS, "complete" => selected.to_set == UI_INVOCATIONS.to_set }
  end

  def observation_verdict(detail)
    invocations = detail.fetch("invocations", [])
    failures = invocations.select { |row| row["status"] == "FAIL" }
    blocked = invocations.select { |row| row["status"] == "BLOCKED" }
    if failures.any?
      ["FAIL", "#{failures.size} independent invocation(s) failed; first: #{failures.first['selection']}: #{failures.first['reason']}"]
    elsif blocked.any?
      ["BLOCKED", "#{blocked.size} independent invocation(s) inconclusive; first: #{blocked.first['selection']}: #{blocked.first['reason']}"]
    elsif detail["complete"] == false
      ["BLOCKED", "Selected observations passed, but this is an explicitly partial cell"]
    else
      ["PASS", "All declared observations completed"]
    end
  end

  def scenario(adb, plan, name)
    raise InvalidEvidence, "Scenario is outside the headless allowlist" unless %w[refresh disconnect terminal].include?(name)
    result = adb.shell("am", "broadcast", "--user", plan["user"].to_s, "-n", "#{plan['package']}/#{RECEIVER}",
                       "-a", RECEIVER_ACTION, "--es", "scenario", name)
    no_shell_error(result)
    expected = %Q(Broadcast completed: result=-1, data="accepted:#{name}")
    unless result.lines.count { |line| line.strip == expected } == 1
      raise InvalidEvidence, "Headless scenario did not return its exact success acknowledgement"
    end
  end

  def parse_sections(text, names)
    matches = text.to_enum(:scan, /^@@WEAR:([a-z_]+)\r?$/).map { Regexp.last_match }
    unless matches.map { |match| match[1] } == names && text[0...matches.first.begin(0)].strip.empty?
      raise InvalidEvidence, "Missing/reordered shell observation fields"
    end
    matches.each_with_index.to_h do |match, index|
      limit = matches[index + 1]&.begin(0) || text.length
      [match[1], text[match.end(0)...limit].strip]
    end
  end

  def observe(adb, plan)
    package = Shellwords.escape(plan["package"])
    script = <<~SH
      set -e
      printf '@@WEAR:boot\\n'; cat /proc/sys/kernel/random/boot_id
      printf '@@WEAR:before\\n'; cat /proc/uptime
      printf '@@WEAR:notifications\\n'; cmd notification list
      printf '@@WEAR:process\\n'
      pids=$(pidof #{package} || true)
      if [ -z "$pids" ]; then printf 'ABSENT\\n'; else
        set -- $pids
        [ "$#" -eq 1 ] || exit 90
        printf '%s\\n' "$1"
        run-as #{package} cat /proc/"$1"/stat
      fi
      printf '@@WEAR:after\\n'; cat /proc/uptime
    SH
    fields = parse_sections(adb.script(script, timeout: 5), %w[boot before notifications process after])
    unless fields["process"] == "ABSENT"
      pid_line, separator, stat = fields["process"].partition("\n")
      raise InvalidEvidence, "Malformed process observation" if separator.empty? || !pid_line.match?(/\A[0-9]+\z/)
      pid = pid_line.to_i
      birth = process_birth(stat, pid)
    end
    sample = Observation.new(boot_id(fields["boot"]), uptime_ms(fields["before"]), uptime_ms(fields["after"]),
                             notification_key(fields["notifications"], plan["package"], plan["user"]), pid, birth)
    validate_observation(sample)
    (adb.directory / "observations.jsonl").open("a") { |file| file.puts JSON.generate(sample.to_h) }
    sample
  end

  def deadline(adb, key)
    notification_deadline(adb.shell("cmd", "notification", "get", key, timeout: 5), key)
  end

  def activity_sample(adb, plan, api)
    resumed = resumed_activities(adb.shell("dumpsys", "activity", "activities", timeout: 5))
    if api >= 36
      raise InvalidEvidence, "No recognizable resumed Activity record" if resumed.empty?
      unless resumed.any? { |row| row.include?(" #{plan['package']}/") }
        raise ObservedFailure, "Ongoing app returned to another Activity during retention"
      end
    end
    { "resumed" => resumed, "retention_guarantee" => api >= 36 ? "required" : "N/A: Wear OS 3" }
  end

  def start_trial(adb, plan, api)
    preflight(adb, plan, api, test_apk: true)
    cell = cell_by_id("api#{api}-192-ru-1.24")
    calibration = run_instrumentation(adb, plan, cell, UI_METHOD, "active_boundary")
    write_json(adb.directory / "pre-trial-calibration.json", calibration)
    validate_passive_timeout(calibration["receipt"]["configuration"])
    fresh_setup(adb, plan, api, "ru")
    raw = adb.shell("am", "start", "-W", "--user", plan["user"].to_s, "-n", "#{plan['package']}/#{ACTIVITY_CLASS}",
                    "--es", "wear_surface_fixture", "active_boundary")
    raise InvalidEvidence, "Could not launch initial synthetic session" unless raw.match?(/^Status: ok\s*$/)
    initial = observe(adb, plan)
    raise InvalidEvidence, "Initial admitted session has no notification/process" unless initial.key && initial.pid
    adb.screenshot("initial.png")
    initial
  end

  def background_for_death(adb, plan)
    home = adb.shell("cmd", "package", "resolve-activity", "--brief", "--components", "--user", plan["user"].to_s,
                     "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME").strip
    no_shell_error(home)
    adb.shell("input", "keyevent", "KEYCODE_HOME")
    limit = monotonic + 5
    reason = "HOME transition was not observed"
    while monotonic < limit
      raw = adb.shell("dumpsys", "activity", "activities", timeout: 5)
      begin
        state = background_activity_state(raw, plan["package"], plan["user"], home)
        write_json(adb.directory / "background-before-kill.json", state)
        return state
      rescue InvalidEvidence => e
        reason = e.message
      end
      sleep(POLL_SECONDS)
    end
    raise InvalidEvidence, reason
  end

  def validate_death_signal(api, scenario_name, death_signal)
    raise InvalidEvidence, "Unknown process-death instrument" unless %w[kill term-default].include?(death_signal)
    if death_signal == "term-default" && (api != 30 || scenario_name == "retention")
      raise InvalidEvidence, "Default-disposition SIGTERM is only available for explicit API30 death trials"
    end
  end

  def default_term_disposition(text, expected_pid)
    no_shell_error(text)
    unless expected_pid.is_a?(Integer) && expected_pid.positive? && text.end_with?("\n")
      raise InvalidEvidence, "Missing signal status or invalid expected PID"
    end
    raise InvalidEvidence, "Unexpectedly large process status" if text.bytesize > 65_536
    fields = %w[Pid Tgid SigCgt SigIgn SigBlk].to_h do |name|
      values = text.scan(/^#{name}:[ \t]*([^\r\n]*)$/).flatten
      raise InvalidEvidence, "Missing or duplicate signal status field: #{name}" unless values.size == 1
      [name, values.first]
    end
    %w[Pid Tgid].each do |name|
      unless fields[name].match?(/\A[1-9][0-9]*\z/) && fields[name].to_i == expected_pid
        raise InvalidEvidence, "Signal status PID/Tgid differs from the verified process"
      end
    end
    %w[SigCgt SigIgn SigBlk].each do |name|
      raise InvalidEvidence, "Malformed signal mask: #{name}" unless fields[name].match?(/\A[0-9a-fA-F]{16}\z/)
      if (fields[name].to_i(16) & 0x4000) != 0
        raise InvalidEvidence, "SIGTERM is caught, ignored, or blocked: #{name}"
      end
    end
    { "pid" => expected_pid, "tgid" => expected_pid, "signal" => 15,
      "masks_hex" => fields.slice("SigCgt", "SigIgn", "SigBlk"),
      "default_disposition_observed" => true, "main_thread_unblocked_observed" => true }
  end

  def signal_process_death(adb, plan, before, api, death_signal)
    validate_death_signal(api, "death", death_signal)
    signal = death_signal == "term-default" ? "-15" : "-9"
    record = { "backend" => death_signal == "term-default" ? "RUN_AS_SIGTERM_DEFAULT_DISPOSITION" : "RUN_AS_SIGKILL",
               "api" => api, "signal" => -signal.to_i, "expected_pid" => before.pid,
               "expected_birth_ticks" => before.birth, "no_fallback_or_retry" => true,
               "status" => "PRECONDITIONS_PENDING_SIGNAL_NOT_YET_SENT" }
    write_json(adb.directory / "signal-backend.json", record)
    if death_signal == "term-default"
      raw = adb.shell("run-as", plan["package"], "cat", "/proc/#{before.pid}/status")
      record["disposition"] = default_term_disposition(raw, before.pid)
      record["status_sha256"] = Digest::SHA256.hexdigest(raw)
      record["status"] = "PRECONDITIONS_VALIDATED_SIGNAL_NOT_YET_SENT"
      write_json(adb.directory / "signal-backend.json", record)
    end
    # No device operation is allowed between this birth check and the signal.
    stat = adb.shell("run-as", plan["package"], "cat", "/proc/#{before.pid}/stat")
    raise InvalidEvidence, "PID was reused before kill" unless process_birth(stat, before.pid) == before.birth
    no_shell_error(adb.shell("run-as", plan["package"], "kill", signal, before.pid.to_s))
    record["status"] = "SIGNAL_COMMAND_RETURNED_SUCCESS_NOT_DEATH_PROOF"
    write_json(adb.directory / "signal-backend.json", record)
    record
  end

  def death_trial(adb, plan, api, disconnected, death_signal = "kill")
    validate_death_signal(api, "death", death_signal)
    initial = start_trial(adb, plan, api)
    original_deadline = deadline(adb, initial.key)
    scenario(adb, plan, "disconnect") if disconnected
    before = observe(adb, plan)
    validate_observation(before, initial)
    if before.key != initial.key || before.pid != initial.pid || before.birth != initial.birth
      raise InvalidEvidence, "Pre-kill process/notification changed"
    end
    stop_at = deadline(adb, before.key)
    if disconnected && stop_at >= original_deadline
      raise ObservedFailure, "Disconnect did not shorten the absolute notification deadline"
    end
    raise InvalidEvidence, "Process kill would occur after the notification deadline" if before.after_ms >= stop_at
    background = background_for_death(adb, plan)
    after_home = observe(adb, plan)
    validate_background_continuity(before, after_home, stop_at, deadline(adb, before.key))
    before = after_home
    cache = adb.command(["exec-out", "run-as", plan["package"], "cat", "no_backup/synthetic_watch_snapshot"], binary: true)
    (adb.directory / "cache-before-kill.bin").binwrite(cache)
    signal_backend = signal_process_death(adb, plan, before, api, death_signal)
    samples = []
    previous = before
    limit = monotonic + [0, (stop_at + WATCHDOG_MS - before.before_ms) / 1000.0].max + 10
    while monotonic < limit
      started = monotonic
      sample = observe(adb, plan)
      validate_observation(sample, previous)
      raise InvalidEvidence, "Target remained alive or restarted after kill" if sample.pid
      samples << sample
      break if sample.key.nil? || sample.before_ms >= stop_at + WATCHDOG_MS
      previous = sample
      sleep([0, POLL_SECONDS - (monotonic - started)].max)
    end
    result = removal_result(samples, stop_at, WATCHDOG_MS)
    adb.screenshot("after-removal.png")
    { "initial" => initial.to_h.transform_keys(&:to_s), "before_kill" => before.to_h.transform_keys(&:to_s),
      "original_deadline_ms" => original_deadline, "disconnected" => disconnected,
      "background" => background, "signal_backend" => signal_backend,
      "removal" => result, "cache_sha256" => sha256(adb.directory / "cache-before-kill.bin") }
  end

  def retention_trial(adb, plan, api)
    initial = start_trial(adb, plan, api)
    prior_deadline = deadline(adb, initial.key)
    next_refresh = initial.after_ms + REFRESH_SECONDS * 1000
    next_activity = initial.after_ms
    receipts = []
    # Ambient entry is setup, outside the 500 ms observation cadence.
    adb.shell("input", "keyevent", "KEYCODE_SLEEP")
    previous = observe(adb, plan)
    validate_observation(previous, initial)
    if [previous.pid, previous.birth, previous.key] != [initial.pid, initial.birth, initial.key]
      raise InvalidEvidence, "Retention process/notification changed during ambient setup"
    end
    first_elapsed = previous.after_ms
    host_limit = monotonic + RETENTION_SECONDS + 30
    while previous.after_ms - first_elapsed < RETENTION_SECONDS * 1000
      started = monotonic
      if monotonic > host_limit
        raise InvalidEvidence, "Retention monotonic clock did not reach the finite observation window"
      end
      sample = observe(adb, plan)
      validate_retention_progress(sample, previous, next_refresh)
      if [sample.pid, sample.birth] != [initial.pid, initial.birth]
        raise InvalidEvidence, "Target process changed during retention"
      end
      raise ObservedFailure, "Ongoing notification disappeared during fresh retention" if sample.key != initial.key
      if sample.after_ms >= next_refresh
        scenario(adb, plan, "refresh")
        refreshed = deadline(adb, sample.key)
        raise ObservedFailure, "Fresh correlated refresh did not renew the lifecycle" if refreshed <= prior_deadline
        receipts << { "elapsed_ms" => sample.after_ms, "deadline_ms" => refreshed }
        prior_deadline = refreshed
        next_refresh += REFRESH_SECONDS * 1000
      end
      if sample.after_ms >= next_activity
        receipts << { "elapsed_ms" => sample.after_ms }.merge(activity_sample(adb, plan, api))
        next_activity = sample.after_ms + 1000
      end
      previous = sample
      sleep([0, POLL_SECONDS - (monotonic - started)].max)
    end
    adb.screenshot("retention-end.png")
    { "duration_ms" => previous.after_ms - first_elapsed, "required_duration_ms" => RETENTION_SECONDS * 1000,
      "refresh_interval_ms" => REFRESH_SECONDS * 1000, "activity_sample_interval_ms" => 1000,
      "notification_poll_target_ms" => 250, "notification_poll_max_ms" => 500, "initial" => initial.to_h,
      "final" => previous.to_h, "events" => receipts,
      "retention_guarantee" => api >= 36 ? "observed on Wear OS 6" : "N/A: older OS behavior recorded" }
  end

  def run_case(args, plan, case_id)
    destination = create_case_directory(args.fetch(:cohort), case_id)
    began = utc
    adb = Adb.new(args[:serial], destination, args[:adb])
    detail = {}
    status, reason = "BLOCKED", "Interrupted or unexpected runner failure"
    begin
      detail = yield adb
      verify_installed(adb, plan, plan["package"], test_apk: %w[ui ambient_expiry].include?(plan["expected"][case_id]["kind"]))
      status, reason = observation_verdict(detail)
    rescue ObservedFailure => e
      status, reason = "FAIL", e.message
    rescue InvalidEvidence, SystemCallError, IOError, ArgumentError => e
      status, reason = "BLOCKED", e.message
    ensure
      unchanged = plan["source"] == source_identity
      status, reason = "BLOCKED", "Source/test/tool bytes changed during the run" unless unchanged
      write_json(destination / "receipt.json", "schema" => 1, "cohort" => plan["cohort"], "case_id" => case_id,
                 "serial" => args[:serial], "started_at" => began, "finished_at" => utc, "status" => status,
                 "reason" => reason, "detail" => detail, "source_unchanged" => unchanged,
                 "artifacts" => artifact_inventory(destination))
    end
    puts JSON.generate("case_id" => case_id, "status" => status, "reason" => reason)
    exit(status == "BLOCKED" ? 2 : 1) unless status == "PASS"
  end

  def report(directory)
    plan = validate_plan(directory)
    receipts = {}
    cases = directory / "cases"
    require_local_path(directory, cases)
    cases.glob("**/receipt.json", File::FNM_DOTMATCH).sort.each do |path|
      relative = path.dirname.relative_path_from(cases).to_s
      require_local_path(directory, path)
      row = strict_json(path.read)
      unless plan["expected"].key?(relative)
        next if row["acceptanceCellId"] && row["hostType"] == "real-MainActivity"
        raise InvalidEvidence, "Unexpected case receipt: #{relative}"
      end
      unless row["case_id"] == relative && row["cohort"] == plan["cohort"]
        raise InvalidEvidence, "Receipt path/cohort mismatch"
      end
      if row["artifacts"] != artifact_inventory(path.dirname)
        raise InvalidEvidence, "Evidence files changed or went missing: #{relative}"
      end
      receipts[relative] = row
    end
    attempts = directory / "manual-attempts"
    require_local_path(directory, attempts)
    unpublished = attempts.directory? ? attempts.children.sort.map do |path|
      require_local_path(directory, path)
      path.relative_path_from(directory).to_s
    end : []
    result = inventory_result(receipts).merge(
      "cohort" => plan["cohort"], "source" => plan["source"]["head"], "unpublished_manual_attempts" => unpublished,
      "cases" => receipts.transform_values { |row| row.slice("status", "reason") }
    )
    write_json(directory / "report.json", result)
    result
  end

  def record_manual(args, plan)
    cohort = args[:cohort]
    case_id = args[:case]
    unless plan.dig("expected", case_id, "kind") == "manual"
      raise InvalidEvidence, "Only declared manual cases can receive an operator verdict"
    end
    prepared = args[:artifacts].map do |path|
      unless path.file? && path.size.positive?
        raise InvalidEvidence, "Manual verdict needs existing, nonempty supporting evidence"
      end
      digest = Digest::SHA256.new
      size = 0
      loop do
        chunk = path.binread(1024 * 1024, size)
        break if !chunk || chunk.empty?
        digest.update(chunk)
        size += chunk.bytesize
        break if chunk.bytesize < 1024 * 1024
      end
      raise InvalidEvidence, "Manual evidence became empty during preflight" if size.zero?
      [path, size, digest.hexdigest]
    end
    destination = create_manual_staging_directory(cohort, case_id)
    prepared.each_with_index do |(path, size, expected_hash), index|
      content = path.binread
      if content.bytesize != size || Digest::SHA256.hexdigest(content) != expected_hash
        raise InvalidEvidence, "Manual evidence changed after preflight"
      end
      (destination / format("operator-%02d-%s", index, path.basename)).binwrite(content)
    end
    write_json(destination / "receipt.json", "schema" => 1, "cohort" => plan["cohort"], "case_id" => case_id,
               "status" => args[:status], "reason" => args[:reason], "recorded_at" => utc, "operator_attestation" => true,
               "artifacts" => artifact_inventory(destination))
    publish_manual_directory(cohort, case_id, destination)
  end

  def create_plan(args)
    cohort = args[:cohort]
    cohort.dirname.mkpath
    cohort.mkdir
    test_package = args[:test_package] || args[:package] + ".test"
    write_json(cohort / "plan.json", "schema" => 1, "cohort" => SecureRandom.hex(16), "created_at" => utc,
               "source" => source_identity, "package" => args[:package], "test_package" => test_package,
               "instrumentation" => test_package + "/androidx.test.runner.AndroidJUnitRunner", "user" => args[:user],
               "apk" => { "path" => args[:apk].realpath.to_s, "sha256" => sha256(args[:apk]) },
               "test_apk" => { "path" => args[:test_apk].realpath.to_s, "sha256" => sha256(args[:test_apk]) },
               "expected" => expected_inventory, "physical_device_claim" => false)
    puts cohort / "plan.json"
  end

  def resolve_cohort(path)
    return path.realpath if path.exist? || path.symlink?
    resolve_cohort(path.dirname) / path.basename
  end

  def parse_options(argv)
    command, *params = argv
    required = { "plan" => %i[apk test_apk], "run-cell" => %i[serial cell],
                 "run-lifecycle" => %i[serial api scenario repetition], "run-ambient-expiry" => %i[serial api editor],
                 "record-manual" => %i[case status reason artifacts], "report" => [] }
    abort "Usage: adb_acceptance.rb {#{required.keys.join('|')}} --cohort DIR [options]" unless required.key?(command)
    args = { command: command, adb: "adb", package: "io.github.stslex.workeeper.dev", user: 0, death_signal: "kill" }
    options = OptionParser.new do |parser|
      parser.on("--cohort DIR") { |s| args[:cohort] = Pathname(s) }
      if command.start_with?("run-")
        parser.on("--serial SERIAL") { |s| args[:serial] = s }
        parser.on("--adb FILE") { |s| args[:adb] = s }
      end
      if %w[run-lifecycle run-ambient-expiry].include?(command)
        parser.on("--api API", AcceptanceModel.exact_choice(%w[30 36])) { |s| args[:api] = s.to_i }
      end
      case command
      when "plan"
        parser.on("--apk FILE") { |s| args[:apk] = Pathname(s) }
        parser.on("--test-apk FILE") { |s| args[:test_apk] = Pathname(s) }
        parser.on("--package NAME", AcceptanceModel.exact_choice(%w[io.github.stslex.workeeper.dev io.github.stslex.workeeper])) { |s| args[:package] = s }
        parser.on("--test-package NAME") { |s| args[:test_package] = s }
        parser.on("--user ID", AcceptanceModel.exact_choice(["0"])) { |s| args[:user] = s.to_i }
      when "run-cell"
        parser.on("--cell ID", AcceptanceModel.exact_choice(matrix.map(&:id))) { |s| args[:cell] = s }
        parser.on("--only SELECTION", AcceptanceModel.exact_choice(UI_INVOCATIONS)) { |s| (args[:only] ||= []) << s }
      when "run-lifecycle"
        parser.on("--scenario NAME", AcceptanceModel.exact_choice(%w[retention death-fresh death-disconnect])) { |s| args[:scenario] = s }
        parser.on("--repetition N", AcceptanceModel.exact_choice(%w[1 2 3])) { |s| args[:repetition] = s.to_i }
        parser.on("--death-signal BACKEND", AcceptanceModel.exact_choice(%w[kill term-default])) { |s| args[:death_signal] = s }
      when "run-ambient-expiry"
        parser.on("--editor NAME", AcceptanceModel.exact_choice(%w[reps weight])) { |s| args[:editor] = s }
      when "record-manual"
        parser.on("--case ID") { |s| args[:case] = s }
        parser.on("--status STATUS", AcceptanceModel.exact_choice(%w[PASS FAIL BLOCKED])) { |s| args[:status] = s }
        parser.on("--reason REASON") { |s| args[:reason] = s }
        parser.on("--artifact FILE") { |s| (args[:artifacts] ||= []) << Pathname(s) }
      end
    end
    unless options.parse(params).empty? && ([:cohort] + required[command]).all? { |key| args[key] }
      abort options.to_s
    end
    cohort = args[:cohort] = resolve_cohort(args[:cohort].expand_path)
    if cohort == ROOT || cohort.ascend.include?(ROOT)
      raise InvalidEvidence, "Evidence output must be outside the repository"
    end
    args
  end

  def main(argv)
    args = parse_options(argv)
    return create_plan(args) if args[:command] == "plan"

    plan = validate_plan(args[:cohort])
    api = args[:api]
    case args[:command]
    when "run-cell"
      cell = cell_by_id(args[:cell])
      run_case(args, plan, "ui/#{cell.id}") { |adb| run_cell(adb, plan, cell, args[:only]) }
    when "run-lifecycle"
      validate_death_signal(api, args[:scenario], args[:death_signal])
      key = "lifecycle/api#{api}/#{args[:scenario]}/#{args[:repetition]}"
      run_case(args, plan, key) do |adb|
        if args[:scenario] == "retention"
          retention_trial(adb, plan, api)
        else
          death_trial(adb, plan, api, args[:scenario] == "death-disconnect", args[:death_signal])
        end
      end
    when "run-ambient-expiry"
      cell = cell_by_id("api#{api}-192-ru-1.24")
      run_case(args, plan, "ambient-expiry/api#{api}/#{args[:editor]}") do |adb|
        preflight(adb, plan, cell.api, test_apk: true)
        run_instrumentation(adb, plan, cell, AMBIENT_METHOD, "active_boundary", args[:editor], true)
      end
    when "record-manual"
      record_manual(args, plan)
    when "report"
      result = report(args[:cohort])
      puts JSON.pretty_generate(result)
      exit(result["status"] == "FAIL" ? 1 : 2) unless result["status"] == "PASS"
    end
  end
end

if $PROGRAM_NAME == __FILE__
  begin
    AdbAcceptance.main(ARGV)
  rescue AcceptanceModel::InvalidEvidence => e
    warn "BLOCKED: #{e.message}"
    exit 2
  end
end
