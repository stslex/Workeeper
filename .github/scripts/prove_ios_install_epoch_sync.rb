# frozen_string_literal: true

require "optparse"
require_relative "ios_app_results"

module ProveIosInstallEpochSync
  extend self
  extend IosCommands
  IDENTITY = "io.github.stslex.workeeper.app.ios.IosInstallEpochSourceTest.orphanCandidateIsNeverAdopted"
  PREFIX = "WORKEEPER_EPOCH_SYNC "
  SOURCE = Pathname(__dir__) / "ios_install_epoch_sync_observer.c"
  BINARY = Pathname("app/ios/build/bin/iosSimulatorArm64/debugTest/test.kexe")
  OUTPUT = Pathname("app/ios/build/install-epoch-sync")

  def check(condition, reason)
    raise ArgumentError, "installation epoch synchronization: #{reason}" unless condition
  end

  def identity(row)
    row.fetch_values("device", "inode")
  end

  def validate_operations(rows, nonce, simulator)
    check(!rows.empty?, "missing observer activation or storage operations")
    check(rows.map { |r| r["sequence"] } == (1..rows.size).to_a, "missing or reordered trace records")
    check(rows.first["operation"] == "activate", "observer was not injected")
    check(rows.all? { |r| r["nonce"] == nonce }, "wrong observer nonce")
    check(rows.map { |r| r["pid"] }.uniq.size == 1 && rows.first["pid"].positive?, "wrong process identity")
    operations = rows.group_by { |row| row.fetch("operation") }
    publications = operations.fetch("linkat", [])
    check(publications.size == 1, "expected one real exclusive publication")
    publication = publications.first
    check(publication["result"] == 0, "publication failed")
    candidate = publication.fetch("path")
    directory = File.dirname(candidate)
    check(File.basename(directory) == "WorkeeperInstallation", "wrong installation directory")
    check(directory.include?("/Devices/#{simulator}/data/"), "storage is outside the owned simulator")
    check(publication["target"] == "#{directory}/install_epoch", "wrong canonical destination")
    check(publication["size"] == 36 && publication["directory"] == false, "candidate is not a completed epoch")
    file = identity(publication)
    opens = operations.fetch("openat", []).select { |r| r["path"] == candidate && r["result"] >= 0 }
    check(opens.size == 1, "missing or ambiguous candidate creation")
    opened = opens.first
    check(%w[create exclusive no_follow].all? { |key| opened[key] == true }, "candidate creation was not exclusive and symlink-safe")
    check(identity(opened) == file && opened["regular"] == true && opened["size"] == 0, "opened a different candidate")
    syncs = operations.fetch("fsync", [])
    candidate_sync = syncs.select { |r| r["path"] == candidate }
    check(candidate_sync.size == 1, "missing or ambiguous candidate fsync")
    synced = candidate_sync.first
    check(synced.values_at("result", "size", "directory") == [0, 36, false], "candidate fsync failed")
    check(identity(synced) == file, "synced a different candidate")
    check(synced["sequence"] < publication["sequence"], "candidate fsync followed publication")
    writes = operations.fetch("write", []).select { |r| r["result"].positive? && (r["path"] == candidate || identity(r) == file) }
    check(writes.any?, "candidate writes were not observed")
    check(writes.all? { |r| identity(r) == file }, "wrote a different candidate")
    check(writes.all? { |r| opened["sequence"] < r["sequence"] }, "candidate write preceded creation")
    check(writes.all? { |r| r["sequence"] < synced["sequence"] }, "candidate write followed fsync")
    check(writes.last["size"] == 36, "last candidate write was incomplete")
    cleanup = operations.fetch("unlinkat", []).select { |r| r["path"] == candidate }
    check(cleanup.size == 1 && cleanup.first["result"] == 0, "owned candidate was not cleaned up")
    removed = cleanup.first
    check(identity(removed) == file, "removed a different candidate")
    check(publication["sequence"] < removed["sequence"], "cleanup preceded publication")
    dirs = syncs.select { |r| r["path"] == directory }
    check(dirs.all? { |r| r["result"] == 0 && r["directory"] == true }, "directory fsync failed")
    check(dirs.map { |r| identity(r) }.uniq.size == 1, "synced different directories")
    check(dirs.any? { |r| publication["sequence"] < r["sequence"] && r["sequence"] < removed["sequence"] },
          "publication directory was not synced before cleanup")
    check(dirs.any? { |r| removed["sequence"] < r["sequence"] }, "candidate cleanup directory was not synced")
    "exclusive candidate creation; candidate fsync before publication; directory fsync before cleanup; cleanup directory fsync"
  end

  def compiler_command(version, sdk, source, library)
    ["xcrun", "--sdk", "iphonesimulator", "clang", "-arch", "arm64", "-mios-simulator-version-min=#{version}",
     "-isysroot", sdk, "-Wall", "-Wextra", "-Werror", "-dynamiclib", source.to_s, "-o", library.to_s]
  end

  def invocation(simulator, binary)
    ["xcrun", "simctl", "spawn", simulator, binary.to_s, "--ktest_filter=#{IDENTITY}", "--ktest_logger=GTEST"]
  end

  def operations(log)
    log.lines(chomp: true).select { |line| line.start_with?(PREFIX) }.map { |line| line.delete_prefix(PREFIX) }
  end

  def validate_receipt(output, binary, toolchain:, invocation_root: Pathname.pwd)
    root = Pathname(invocation_root)
    receipt = JSON.parse((output / "receipt.json").read)
    check(receipt["exit_code"] == 0, "Native process did not exit successfully")
    check(receipt["xcode"] == toolchain["xcode"], "observer Xcode differs from execution job")
    check(receipt["sdk"] == toolchain["iphonesimulator_sdk"], "observer SDK differs from execution job")
    compiled = receipt.fetch("build_command").dup
    check(compiled.size == 16, "unexpected observer compiler invocation")
    [13, 15].each { |i| compiled[i] = (root / compiled[i]).to_s }
    expected = compiler_command(receipt["sdk"], toolchain["iphonesimulator_sdk_path"],
                                root / ".github/scripts/ios_install_epoch_sync_observer.c", root / output / "observer.dylib")
    check(compiled == expected, "observer compiler invocation differs")
    { "binary" => binary, "observer_source" => SOURCE, "observer" => output / "observer.dylib", "log" => output / "native.log" }
      .each { |key, path| check(receipt["#{key}_sha256"] == digest(path), "#{key} differs") }
    log = (output / "native.log").read
    started = log.scan(/^\[ RUN\s+\] (\S+)\s*$/).flatten
    passed = log.scan(/^\[\s+OK\s+\] (\S+)(?:\s+.*)?$/).flatten
    check(started == [IDENTITY] && passed == started, "expected exactly the isolated passing Native case")
    check(!log.match?(/^\[\s*FAILED\s*\]/), "Native case failed")
    rows = operations(log).map { |line| JSON.parse(line) }
    check(rows == (output / "operations.jsonl").readlines.map { |line| JSON.parse(line) }, "parsed operations differ from Native log")
    check(receipt["started_ns"] < receipt["ended_ns"], "invalid execution interval")
    check(receipt["nonce"].match?(/\A[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\z/), "invalid nonce")
    check(receipt["command"] == invocation(receipt["simulator"], root / binary), "wrong Native invocation")
    validate_operations(rows, receipt["nonce"], receipt["simulator"])
  end

  def run(simulator, binary, output)
    check(simulator == ENV.fetch("WORKEEPER_DATABASE_TEST_SIMULATOR"), "caller does not own the simulator")
    check(binary.file? && binary.size?, "missing or empty simulator test binary: #{binary}")
    output.mkpath
    sdk = command("xcrun", "--sdk", "iphonesimulator", "--show-sdk-path")
    version = command("xcrun", "--sdk", "iphonesimulator", "--show-sdk-version")
    xcode = command("xcodebuild", "-version")
    library = output / "observer.dylib"
    build = compiler_command(version, sdk, SOURCE, library)
    command(*build)
    nonce = uuid
    env = { "SIMCTL_CHILD_DYLD_INSERT_LIBRARIES" => library.realpath.to_s,
            "SIMCTL_CHILD_WORKEEPER_EPOCH_SYNC_NONCE" => nonce,
            "SIMCTL_CHILD_WORKEEPER_DATABASE_TEST_SIMULATOR" => simulator }
    argv = invocation(simulator, binary.realpath)
    receipt = { command: argv, build_command: build, nonce: nonce, simulator: simulator, xcode: xcode, sdk: version,
                started_ns: Process.clock_gettime(Process::CLOCK_REALTIME, :nanosecond),
                binary_sha256: digest(binary), observer_source_sha256: digest(SOURCE), observer_sha256: digest(library) }
    log = ""
    begin
      status, log = capture(argv, timeout: 120, env: env, binary: true)
      receipt[:exit_code] = status || 124
      receipt[:error] = "Native process exceeded 120 seconds" unless status
    ensure
      receipt[:ended_ns] = Process.clock_gettime(Process::CLOCK_REALTIME, :nanosecond)
      (output / "native.log").binwrite(log)
      receipt[:log_sha256] = digest(output / "native.log")
      (output / "receipt.json").write(JSON.pretty_generate(receipt) + "\n")
      (output / "operations.jsonl").write(operations(log).join("\n") + "\n")
    end
    puts validate_receipt(output, binary, toolchain: { "xcode" => xcode, "iphonesimulator_sdk" => version,
                                                       "iphonesimulator_sdk_path" => sdk })
  end
end

if $PROGRAM_NAME == __FILE__
  binary = ProveIosInstallEpochSync::BINARY
  output = ProveIosInstallEpochSync::OUTPUT
  simulator = nil
  OptionParser.new do |opts|
    opts.on("--simulator ID") { |s| simulator = s }
    opts.on("--binary PATH") { |s| binary = Pathname(s) }
    opts.on("--output PATH") { |s| output = Pathname(s) }
  end.parse!
  abort "expected --simulator ID" unless simulator && ARGV.empty?
  ProveIosInstallEpochSync.run(simulator, binary, output)
end
