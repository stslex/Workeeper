"""Build and exercise the installed iOS product on CI-owned simulator data for release verification."""
import contextlib
import json
import os
import plistlib
import shutil
import signal
import sqlite3
import subprocess
import sys
import tempfile
import time
import uuid
from pathlib import Path

from ios_app_results import RECOVERY, require, validate, validate_embed
from ios_replacement_crashes import POINTS, trial, validate_crash_cases

BUNDLE = "io.github.stslex.workeeper.dev"
PROJECT = "iosApp/Workeeper.xcodeproj"
ROOT = Path("build/kmp-verification")
APP = ROOT / "installed"
PHOTO_FIXTURE = Path("iosApp/WorkeeperUITests/Fixtures/workeeper-picker.png")
KOTLIN_DAEMON_CLASS = "org.jetbrains.kotlin.daemon.KotlinCompileDaemon"
GRADLE_DAEMON_CLASS = "org.gradle.launcher.daemon.bootstrap.GradleDaemon"
GRADLE_STOP_TIMEOUT_SECONDS = 30
KOTLIN_STOP_TIMEOUT_SECONDS = 15
KOTLIN_KILL_TIMEOUT_SECONDS = 5


def command(*args):
    return subprocess.check_output(args, text=True).strip()


def owned_simulator_runtime(udid, inventory):
    for runtime, devices in inventory.get("devices", {}).items():
        for entry in devices:
            if entry.get("udid") == udid:
                return {"simulator": udid, "runtime": runtime, "name": entry.get("name", "")}
    raise ValueError(f"owned simulator {udid} missing from simctl inventory")


def is_java_daemon_command(command_line, main_class):
    tokens = command_line.split()
    if main_class not in tokens:
        return False
    exe = []
    for token in tokens[: tokens.index(main_class)]:
        if token.startswith("-"):
            break
        exe.append(token)
    if not exe:
        return False
    executable = " ".join(exe)
    if executable == "java":
        return len(exe) == 1
    return executable.endswith("/java") and (
        len(exe) == 1 or (executable.startswith("/") and not any(part.startswith("/") for part in exe[1:]))
    )


def is_kotlin_daemon_command(command_line):
    return is_java_daemon_command(command_line, KOTLIN_DAEMON_CLASS)


def daemon_pids(main_class):
    result = subprocess.run(
        ["ps", "-axww", "-o", "pid=,uid=,stat=,args="],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        timeout=10,
        check=True,
    )
    uid = os.getuid()
    self_pid = os.getpid()
    pids = []
    for line in result.stdout.splitlines():
        fields = line.split(None, 3)
        if len(fields) < 4:
            continue
        pid_text, uid_text, state, args = fields
        if not (pid_text.isdigit() and uid_text.isdigit()):
            continue
        pid = int(pid_text)
        if int(uid_text) != uid or pid == self_pid or state.startswith("Z"):
            continue
        if is_java_daemon_command(args, main_class):
            pids.append(pid)
    return sorted(pids)


def kotlin_daemon_pids():
    return daemon_pids(KOTLIN_DAEMON_CLASS)


def gradle_daemon_pids():
    return daemon_pids(GRADLE_DAEMON_CLASS)


def _signal_pids(pids, sig):
    sent = []
    for pid in pids:
        try:
            os.kill(pid, sig)
            sent.append(pid)
        except ProcessLookupError:
            pass
    return sent


def _wait_for_daemons(timeout, include_gradle=False):
    deadline = time.monotonic() + timeout
    while True:
        kotlin = kotlin_daemon_pids()
        gradle = gradle_daemon_pids() if include_gradle else []
        if not kotlin and not gradle:
            return [], []
        delay = deadline - time.monotonic()
        if delay <= 0:
            return kotlin, gradle
        time.sleep(min(0.25, delay))


def stop_build_daemons():
    try:
        stop = subprocess.run(
            ["./gradlew", "--stop"],
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            timeout=GRADLE_STOP_TIMEOUT_SECONDS,
        )
        summary = " | ".join(line.strip() for line in stop.stdout.splitlines() if line.strip())
        suffix = f" ({summary})" if summary else ""
        print(f"exit {stop.returncode}: ./gradlew --stop{suffix}", flush=True)
    except subprocess.TimeoutExpired:
        print(f"./gradlew --stop timed out after {GRADLE_STOP_TIMEOUT_SECONDS}s", flush=True)
    kotlin_pids = kotlin_daemon_pids()
    if kotlin_pids:
        sent = _signal_pids(kotlin_pids, signal.SIGTERM)
        if sent:
            print(f"Sent SIGTERM to Kotlin daemon PIDs: {sent}", flush=True)
    remaining_kotlin, remaining_gradle = _wait_for_daemons(KOTLIN_STOP_TIMEOUT_SECONDS, include_gradle=True)
    if remaining_kotlin:
        killed = _signal_pids(remaining_kotlin, signal.SIGKILL)
        if killed:
            print(f"Sent SIGKILL to Kotlin daemon PIDs: {killed}", flush=True)
        _wait_for_daemons(KOTLIN_KILL_TIMEOUT_SECONDS, include_gradle=False)
    if remaining_gradle:
        remaining_gradle = gradle_daemon_pids()
        if remaining_gradle:
            print(f"Warning: Gradle daemon PIDs survived stop wait: {remaining_gradle}", flush=True)


def run(args, log, expected=0):
    with log.open("x") as outfile:
        process = subprocess.run(args, stdout=outfile, stderr=subprocess.STDOUT)
    print(f"exit {process.returncode}: {' '.join(map(str, args))}", flush=True)
    if process.returncode != expected:
        print(log.read_text(errors="replace")[-12000:], file=sys.stderr)
        raise ValueError(f"{log}: expected exit {expected}, observed {process.returncode}")
    return process.returncode


def boot_device(udid):
    command("xcrun", "simctl", "boot", udid)
    command("xcrun", "simctl", "bootstatus", udid, "-b")


@contextlib.contextmanager
def device(label, runtime, *, boot=True):
    name = f"Workeeper-app-{os.environ['GITHUB_RUN_ID']}-{os.environ['GITHUB_RUN_ATTEMPT']}-{label}"
    udid = command("xcrun", "simctl", "create", name, "com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro", runtime)
    try:
        if boot:
            boot_device(udid)
        yield udid
    finally:
        subprocess.run(["xcrun", "simctl", "shutdown", udid], check=False)
        command("xcrun", "simctl", "delete", udid)


def views(bundle, directory):
    for view in ("summary", "tests"):
        run(["xcrun", "xcresulttool", "get", "test-results", view, "--path", bundle], directory / f"{view}.json")
    return [json.loads((directory / f"{view}.json").read_text()) for view in ("summary", "tests")]


def exercise(runtime, build_root):
    evidence = APP / "positive"
    evidence.mkdir()
    derived = build_root / "positive"
    with device("positive", runtime, boot=False) as udid:
        xcode = [
            "xcodebuild",
            "-project",
            PROJECT,
            "-scheme",
            "Workeeper",
            "-configuration",
            "Debug",
            "-destination",
            f"platform=iOS Simulator,id={udid}",
            "-derivedDataPath",
            str(derived),
            "-parallel-testing-enabled",
            "NO",
        ]
        embed = evidence / "build.log"
        run([*xcode, "WORKKEEPER_CI_GRADLE=YES", "build-for-testing"], embed)
        stop_build_daemons()
        count = validate_embed(embed.read_text())
        boot_device(udid)
        observed_runtime = owned_simulator_runtime(udid, json.loads(command("xcrun", "simctl", "list", "-j")))
        require(PHOTO_FIXTURE.is_file(), f"missing test photo fixture: {PHOTO_FIXTURE}")
        command("xcrun", "simctl", "addmedia", udid, str(PHOTO_FIXTURE))
        bundle = evidence / "Workeeper.xcresult"
        args = [*xcode, "-resultBundlePath", str(bundle.absolute())]
        code = run([*args, "test-without-building"], evidence / "test.log")
        summary, tests = views(bundle, evidence)
        identities = validate(summary, tests, udid)
        record = {
            "device": observed_runtime,
            "identities": identities,
            "exit": code,
            "summary": count,
            "bundle_id": BUNDLE,
            "scheme": "Workeeper",
        }
        (evidence / "run.json").write_text(json.dumps(record, indent=2))
        recovery(udid, evidence, derived)
    shutil.rmtree(derived)


def recovery(udid, evidence, derived):
    def app_running():
        jobs = command("xcrun", "simctl", "spawn", udid, "launchctl", "list").splitlines()
        return any(fields[0].isdigit() and BUNDLE + "[" in fields[-1] for row in jobs if (fields := row.split()))

    if app_running():
        command("xcrun", "simctl", "terminate", udid, BUNDLE)
    require(not app_running(), "installed app is still using its database")
    data = Path(command("xcrun", "simctl", "get_app_container", udid, BUNDLE, "data"))
    require(udid in data.parts and "Application" in data.parts, "unowned app container")
    path = data / "Library/Application Support/Workeeper/app.db"
    require(path.is_file(), "installed app database missing")
    sentinel = str(uuid.uuid4())
    with contextlib.closing(sqlite3.connect(path)) as db, db:
        db.execute("CREATE TABLE phase8_sentinel (value TEXT PRIMARY KEY)")
        db.execute("INSERT INTO phase8_sentinel VALUES (?)", (sentinel,))
        db.execute("PRAGMA user_version = 87008")
    original, = (derived / "Build/Products").glob("*.xctestrun")
    with original.open("rb") as stream:
        test_run = plistlib.load(stream)
    if "TestConfigurations" in test_run:
        ui, = [
            target
            for config in test_run["TestConfigurations"]
            for target in config["TestTargets"]
            if target["BlueprintName"] == "WorkeeperUITests"
        ]
    else:
        ui = test_run["WorkeeperUITests"]
    ui.setdefault("EnvironmentVariables", {})["EXPECTED_RECOVERY"] = "YES"
    control = original.with_name("unsupported-version.xctestrun")
    with control.open("xb") as stream:
        plistlib.dump(test_run, stream)
    xcode = [
        "xcodebuild",
        "-xctestrun",
        str(control),
        "-destination",
        f"platform=iOS Simulator,id={udid}",
        "-parallel-testing-enabled",
        "NO",
    ]
    folder = evidence / "recovery"
    folder.mkdir()
    bundle = folder / "Recovery.xcresult"
    run([*xcode, "-resultBundlePath", str(bundle.absolute()), "-only-testing:" + RECOVERY, "test-without-building"], evidence / "recovery.log")
    summary, tests = views(bundle, folder)
    require(validate(summary, tests, udid, required={RECOVERY}) == {RECOVERY: "Passed"}, "recovery proof missing")
    current = Path(command("xcrun", "simctl", "get_app_container", udid, BUNDLE, "data"))
    require(udid in current.parts and "Application" in current.parts, "lost owned data container")
    path = current / path.relative_to(data)
    with contextlib.closing(sqlite3.connect(path.as_uri() + "?mode=ro", uri=True)) as db:
        require(db.execute("PRAGMA user_version").fetchone() == (87008,), "unsupported database version changed")
        require(db.execute("SELECT value FROM phase8_sentinel").fetchall() == [(sentinel,)], "sentinel changed")
    (evidence / "sentinel.json").write_text(json.dumps({"version": 87008, "sentinel": sentinel, "device": udid}))


def exercise_replacements(runtime, build_root, evidence, tree, own_device):
    evidence.mkdir()
    nonce = str(uuid.uuid4())
    derived = build_root / "replacement"
    with own_device("replacement-build", runtime, boot=False) as device_id:
        xcode = [
            "xcodebuild",
            "-project",
            PROJECT,
            "-scheme",
            "Workeeper",
            "-configuration",
            "Debug",
            "-destination",
            f"platform=iOS Simulator,id={device_id}",
            "-derivedDataPath",
            str(derived),
            "-parallel-testing-enabled",
            "NO",
            "SWIFT_ACTIVE_COMPILATION_CONDITIONS=$(inherited) WORKKEEPER_REPLACEMENT_FIXTURE",
            "WORKKEEPER_REPLACEMENT_FIXTURE=YES",
            "WORKKEEPER_CI_GRADLE=YES",
            "build-for-testing",
        ]
        run(xcode, evidence / "build.log")
    stop_build_daemons()
    build_summary = validate_embed((evidence / "build.log").read_text())
    products = derived / "Build/Products"
    plan, = products.glob("*.xctestrun")
    app = products / "Debug-iphonesimulator/Workeeper.app"
    cases = {}
    for point in ("Warm", "Prepared", "Renamed", "Committed", "Delivered"):
        folder = evidence / point
        folder.mkdir()
        with own_device("replacement-" + point, runtime) as device_id:
            cases[point] = trial(device_id, app, plan, folder, nonce, tree, point, views)
        (folder / "case.json").write_text(json.dumps(cases[point], indent=2))
        print(f"Installed {point} passed on {device_id}", flush=True)
    require("Warm" in cases and set(cases["Warm"]) >= {"barrier", "timeout", "successor", "live_rows"}, "missing Warm case")
    validate_crash_cases({point: cases[point] for point in POINTS}, tree, BUNDLE, nonce)
    record = {"nonce": nonce, "source_tree": tree, "build": build_summary, "cases": cases}
    (evidence / "run.json").write_text(json.dumps(record, indent=2))


def main():
    APP.mkdir(parents=True, exist_ok=True)
    available = json.loads(command("xcrun", "simctl", "list", "runtimes", "-j"))["runtimes"]
    runtime = max(
        (r for r in available if r["isAvailable"] and ".iOS-" in r["identifier"]),
        key=lambda r: tuple(map(int, r["version"].split("."))),
    )["identifier"]
    tree = command("git", "rev-parse", "HEAD^{tree}")
    with tempfile.TemporaryDirectory(prefix="workeeper-app-", dir=os.environ["RUNNER_TEMP"]) as tmp:
        root = Path(tmp).resolve()
        run(["xcodebuild", "-list", "-project", PROJECT], APP / "project.log")
        exercise(runtime, root)
        exercise_replacements(runtime, root, APP / "replacement", tree, device)


if __name__ == "__main__":
    main()
