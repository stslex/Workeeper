"""External process-loss probes and direct checkpoint assertions for a simulator installed by this run."""
import contextlib
import hashlib
import json
import os
from pathlib import Path
import plistlib
import re
import shutil
import signal
import sqlite3
import subprocess
import time
import uuid

from ios_app_results import require, validate
from ios_replacement_destination import wait_for_destination

TEST = "WorkeeperUITests/ReplacementRowsTests/testNormalLaunchRecoversExactTrainingAndExercise"
WARM_TEST = "WorkeeperUITests/ReplacementRowsTests/testWarmSwapShowsOnlyIncomingRows"
BUNDLE = "io.github.stslex.workeeper.dev"
RUNNER = BUNDLE + ".WorkeeperUITests.xctrunner"
STARTUP_SECONDS = 360

POINTS = {
    "Prepared": ("Prepared", "A", "A"),
    "Renamed": ("Prepared", "B", "A"),
    "Committed": ("Committed", "B", "B"),
    "Delivered": ("Finalized", "B", "B"),
}
RELAUNCH_CHECKPOINTS = {
    "deployed": "relaunch",
    "post-acknowledgement": "intermediate_launch",
    "post-write": "post_write",
}


def digest(path):
    hasher = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            hasher.update(block)
    return hasher.hexdigest()


def check_ids(values, label):
    require(len(values) == len(set(values)), f"duplicate {label}")
    for value in values:
        require(str(uuid.UUID(value)) == value.lower(), f"invalid {label}")


def require_same_deployment(baseline, observed):
    require(observed["container"] == baseline["container"], "data-container path mismatch")
    require(observed == baseline, "installed target identity changed")


def validate_crash_cases(cases, source, bundle, run_nonce):
    require(set(cases) == set(POINTS), "missing durable crash case")
    receipts, launches, pids, devices = [], [], [], []
    for point, (phase, installed, recovered) in POINTS.items():
        case = cases[point]
        before, after, again = [case[k] for k in ("barrier", "relaunch", "post_write")]
        require(before["barrier"] == point and before["phase"] == phase, "wrong durable barrier")
        require(
            case["observed_pre_kill"] == installed and case["observed_recovery"] == recovered,
            "dataset differs from durable phase",
        )
        check_ids([before["owner"], before["prior_undo"]], "restore owner")
        require(
            case["active_undo"] == (before["owner"] if recovered == "B" else before["prior_undo"]),
            "wrong undo owner after process loss",
        )
        require(
            case["terminal"] == ("RestoreSucceeded" if recovered == "B" else "RestoreFailed"),
            "wrong terminal origin",
        )
        require(case["signal"] == 9 and case["exit_observed"] is True, "missing process exit")
        require(case["post_write_survived"] is True, "missing durable post-recovery write")
        require(case["late_write_present"] is (recovered == "A"), "late-write sentinel mismatch")
        for event in (before, after, again):
            require(event["source_tree"] == source and event["nonce"] == run_nonce, "wrong crash source or nonce")
            require(event["bundle"] == bundle and event["udid"] == before["udid"], "installation changed during recovery")
            require(event["container"] == before["container"], "data-container path mismatch")
            require(before["udid"] in Path(event["container"]).parts, "container belongs to another device")
            require(isinstance(event["pid"], int) and event["pid"] > 1, "missing app PID")
            receipts.append(event["receipt"])
            launches.append(event["launch"])
            pids.append(event["pid"])
        devices.append(before["udid"])
    check_ids(receipts, "receipt")
    check_ids(launches, "launch")
    check_ids(devices, "case device")
    require(len(set(pids)) == len(pids), "reused crash process")


def validate_barrier_sample(point, case, sample, nonce):
    before, measured = case["barrier"], sample["barrier"]
    check_ids([before["owner"], before["prior_undo"]], "restore owner")
    if point == "Warm":
        # Serving can be recorded again in the same launch, with a fresh receipt.
        for event in (measured, before):
            require(isinstance(event.get("receipt"), str), "missing warm barrier receipt")
            check_ids([event["receipt"]], "warm barrier receipt")
        require(measured == dict(before, receipt=measured["receipt"]), "barrier receipt differs")
        require(measured["barrier"] == "Serving" and measured["phase"] == "B", "wrong warm serving barrier")
    else:
        require(measured == before, "barrier receipt differs")
    rows = expected(["A", "Late A"] if point == "Prepared" else ["B"], nonce)
    summary = case["live_rows"] if point == "Warm" else case["live_rows_before_kill"]
    require(
        sample["live_rows"] == [list(row) for row in summary] == [list(row) for row in rows],
        "barrier SQL rows differ",
    )


def validate_launches(point, initial, events):
    observed = [event for event in events if event["barrier"] == "Launch"]
    launches = {event["launch"]: event for event in observed}
    require(
        len(observed) == len(launches) == (1 if point == "Warm" else 4) and initial in launches,
        "missing independent launches",
    )
    for launch, event in launches.items():
        phase = "Fixture" if launch == initial else "Normal"
        require(event["phase"] == phase and event["owner"] == event["prior_undo"] == "", "wrong launch role")
    return launches


def validate_warm_observations(case, events):
    serving, timeout, successor = (case[key] for key in ("barrier", "timeout", "successor"))
    require(
        [event for event in events if event["barrier"] == "LeaseTimedOut"] == [timeout]
        and [event for event in events if event["barrier"] == "SuccessorAdmitted"] == [successor],
        "incomplete warm ownership proof",
    )
    check_ids([serving["owner"], serving["prior_undo"], timeout["owner"]], "warm restore owner")
    require(
        timeout["prior_undo"] == successor["prior_undo"] == serving["prior_undo"]
        and successor["owner"] == serving["owner"],
        "wrong warm admission owner",
    )
    generations = re.fullmatch(r"([1-9][0-9]*)/([1-9][0-9]*)", successor["phase"])
    require(
        generations and generations[1] == timeout["phase"] and generations[1] != generations[2],
        "wrong warm admission generations",
    )


def validate_recovery_observations(case, events):
    before, delivered = case["barrier"], case["relaunch"]
    deliveries = [event for event in events if event["barrier"] == "Delivered" and event != before]
    require(deliveries == [delivered], "missing raw terminal delivery")
    require(
        delivered["phase"] == case["terminal"]
        and delivered["owner"] == case["terminal_owner"]
        and delivered["prior_undo"] == case["active_undo"],
        "terminal differs from raw delivery",
    )
    if case["terminal"] == "RestoreFailed":
        check_ids([delivered["owner"]], "compensation owner")
        require(delivered["owner"] not in (before["owner"], before["prior_undo"]), "compensation reused restore owner")
    else:
        require(delivered["owner"] == before["owner"], "committed terminal has another owner")
    admissions = [event for event in events if event["barrier"] == "Admitted"]
    intermediate, post_write = case["intermediate_launch"], case["post_write"]
    expected_launches = {delivered["launch"], intermediate["launch"], post_write["launch"]}
    require(
        len(admissions) == len(expected_launches) == 3
        and before["launch"] not in expected_launches
        and {event["launch"] for event in admissions} == expected_launches
        and intermediate in admissions
        and post_write in admissions,
        "missing raw recovery launch",
    )
    require(all(event["prior_undo"] == case["active_undo"] for event in admissions), "active undo differs from raw admission")
    finalized = [event for event in events if event["barrier"] == "Finalized"]
    if before["barrier"] == "Delivered":
        require(not finalized, "terminal finalized again after delivery")
    else:
        require(
            len(finalized) == 1
            and finalized[0] == dict(delivered, barrier="Finalized", receipt=finalized[0]["receipt"]),
            "finalization differs from raw delivery",
        )


def validate_relaunch_checkpoints(case, raw, relaunches):
    require(
        isinstance(relaunches, dict) and relaunches.keys() == RELAUNCH_CHECKPOINTS.keys(),
        "missing ordered relaunch checkpoints",
    )
    for stage, role in RELAUNCH_CHECKPOINTS.items():
        event, observed = case[role], relaunches[stage]
        require(
            event["launch"] == observed["launch"] and event["pid"] == observed["pid"],
            f"recovery launch differs at {stage}",
        )
        check_ids([event["launch"]], "recovery launch")
        path = raw / (event["launch"] + "-Admitted.json")
        require(
            path.is_file() and not path.is_symlink() and digest(path) == observed["admission_sha256"],
            f"raw admission differs at {stage}",
        )
        admission = json.loads(path.read_bytes())
        require(
            admission["barrier"] == "Admitted"
            and admission["pid"] == observed["pid"]
            and admission["launch"] == observed["launch"],
            f"raw admission differs at {stage}",
        )


def sim(*parts):
    return subprocess.check_output(["xcrun", "simctl", *map(str, parts)], text=True).strip()


def row_sets(database, nonce):
    require(database.is_file() and not database.is_symlink(), f"missing owned database {database.name}")
    with contextlib.closing(sqlite3.connect(database.as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
        pairs = db.execute(
            "SELECT t.name,e.name FROM training_table AS t "
            "JOIN training_exercise_table AS r ON r.training_uuid=t.uuid "
            "JOIN exercise_table AS e ON e.uuid=r.exercise_uuid"
        ).fetchall()
        return sorted((t, e) for t, e in pairs if t.endswith(nonce) or e.endswith(nonce))


def expected(labels, nonce):
    return sorted((f"{label} training {nonce}", f"{label} exercise {nonce}") for label in labels)


def running(udid):
    jobs = [line.split() for line in sim("spawn", udid, "launchctl", "list").splitlines()]
    return [int(row[0]) for row in jobs if len(row) == 3 and row[0].isdigit() and BUNDLE + "[" in row[2]]


def wait_until(probe, timeout, reason):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        value = probe()
        if value:
            return value
        time.sleep(0.2)
    raise RuntimeError(reason)


def read_event(path):
    if not path.exists():
        return None
    require(path.is_file() and not path.is_symlink(), "unsafe receipt file")
    return json.loads(path.read_text())


def journal_transactions(udid):
    predicate = (
        'process == "installd" AND category == "TransactionLog" AND '
        f'eventMessage BEGINSWITH "{BUNDLE}/"'
    )
    log = sim("spawn", udid, "log", "show", "--style", "compact", "--info", "--last", "1h", "--predicate", predicate)
    return [line for line in log.splitlines() if f"TransactionLog] {BUNDLE}/" in line]


def deployment(udid):
    data, app = [Path(sim("get_app_container", udid, BUNDLE, kind)).resolve(strict=True) for kind in ("data", "app")]
    require(udid in data.parts and udid in app.parts, "installation outside the owned simulator")
    info = plistlib.loads((app / "Info.plist").read_bytes())
    require(info["CFBundleIdentifier"] == BUNDLE, "wrong deployed target")
    executable = app / info["CFBundleExecutable"]
    return {
        "container": str(data),
        "executable": str(executable),
        "executable_inode": executable.stat().st_ino,
        "container_inode": data.stat().st_ino,
        "bundle_inode": app.stat().st_ino,
    }


def inspect_barrier(point, before, data, nonce):
    owners = [before[key] for key in ("owner", "prior_undo")]
    require(owners[0] != owners[1] and all(str(uuid.UUID(v)) == v for v in owners), "invalid undo identities")
    support = data / "Library/Application Support"
    live = row_sets(support / "Workeeper/app.db", nonce)
    installed = "A" if point == "Prepared" else "B"
    require(
        live == expected(["A", "Late A"] if installed == "A" else ["B"], nonce),
        "wrong live training/exercise rows before SIGKILL",
    )
    check_owners = owners[:1] if point == "Warm" else owners
    for owner, names in zip(check_owners, (["A", "Late A"], ["P"])):
        database = support / "WorkeeperInstallation" / ("undo_" + owner + ".db")
        require(row_sets(database, nonce) == expected(names, nonce), "wrong immutable undo rows")
    return live


def coordinate(proc, folder, udid, nonce, token, source, point, built_executable, started):
    def wait(probe, timeout, reason):
        def checked():
            require(proc.poll() is None, f"XCTest exited before {reason}")
            return probe()

        return wait_until(checked, timeout, reason)

    def checkpoint_ready(directory, stage):
        marker = directory / (stage + ".ready")
        if not marker.is_file():
            return False
        require(not marker.is_symlink() and marker.read_text() == token, "wrong test runner checkpoint")
        return True

    last_observed = None

    def runner_started():
        nonlocal last_observed
        try:
            lookup = subprocess.run(
                ["xcrun", "simctl", "get_app_container", udid, RUNNER, "data"],
                capture_output=True,
                text=True,
                timeout=5,
            )
        except subprocess.TimeoutExpired:
            return False
        if lookup.returncode:
            return False
        try:
            data = Path(lookup.stdout.strip()).resolve(strict=True)
            require(udid in data.parts, "test runner on another simulator")
            if data != last_observed:
                print(f"{point} observed XCTRunner data container {data.name} on {udid}", flush=True)
                last_observed = data
            directory = data / "Library/Caches" / ("PhaseNine-" + token)
            if not checkpoint_ready(directory, "runner-started"):
                return False
        except FileNotFoundError:
            return False
        print(f"{point} accepted XCTRunner data container {data.name} on {udid}", flush=True)
        return directory

    handshake = wait(runner_started, started + STARTUP_SECONDS - time.monotonic(), "XCTest runner startup")
    test_entry = time.monotonic()
    print(f"{point} XCTest started after {test_entry - started:.1f}s", flush=True)
    wait(lambda: checkpoint_ready(handshake, "deployed"), 180, "fixture deployment readiness")
    print(f"{point} fixture ready {time.monotonic() - test_entry:.1f}s after XCTest entry", flush=True)
    baseline = deployment(udid)
    data = Path(baseline["container"])
    receipts = data / "Library/Caches/PhaseNine"
    tested_executable = Path(baseline["executable"])
    require(digest(tested_executable) == digest(built_executable), "XCTest deployed a different executable")
    for library in built_executable.parent.glob("*.debug.dylib"):
        require(digest(tested_executable.parent / library.name) == digest(library), "XCTest deployed a different app library")
    tx = journal_transactions(udid)
    require(any("Success (End) : Install (New)" in row for row in tx), "missing initial target deployment")
    (folder / "install-before.log").write_text("\n".join(tx) + "\n")
    identity = {"udid": udid, "bundle": BUNDLE, "nonce": nonce, "case_nonce": token, "source_tree": source}
    observations = {}
    relaunches = {}
    admissions = []

    def observe(stage):
        actual = deployment(udid)
        observations[stage] = actual
        (folder / "deployment.json").write_text(
            json.dumps(
                {**identity, "point": point, "baseline": baseline, "observations": observations, "relaunches": relaunches},
                indent=2,
            )
        )
        require_same_deployment(baseline, actual)

    def validate_event(event):
        require(event is not None and all(event[k] == v for k, v in identity.items()), "fixture identity mismatch")
        require(event["container"] == baseline["container"], "fixture data-container path mismatch")
        return event

    def release_test(stage):
        require(checkpoint_ready(handshake, stage), "missing test runner checkpoint")
        (handshake / (stage + ".continue")).write_text(token)

    observe("baseline")
    launch, = receipts.glob("*-Launch.json")
    initial = validate_event(read_event(launch))
    pid = initial["pid"]
    require(initial["phase"] == "Fixture" and running(udid) == [pid], "wrong initial fixture process")
    (receipts / ("start-" + token)).write_text(initial["launch"])

    def barrier():
        error = read_event(receipts / "Error.json")
        require(error is None, f"fixture failed: {error}")
        require(running(udid) == [pid], "fixture exited before durable barrier")
        return read_event(receipts / (("Serving" if point == "Warm" else point) + ".json"))

    before = validate_event(wait(barrier, 150, "the durable barrier"))
    require(before["pid"] == pid and before["launch"] == initial["launch"], "barrier belongs to another launch")
    observe("barrier")
    live = inspect_barrier(point, before, data, nonce)
    (folder / "barrier.json").write_text(json.dumps({"barrier": before, "live_rows": live}, indent=2))

    if point == "Warm":
        release_test("deployed")
    else:
        executable = subprocess.check_output(["ps", "-p", str(pid), "-o", "comm="], text=True).strip()
        require(Path(executable).resolve() == tested_executable and running(udid) == [pid], "unowned barrier PID")
        os.kill(pid, signal.SIGKILL)
        wait(lambda: not running(udid), 20, "external SIGKILL exit")
        observe("exit")
        (folder / "kill.json").write_text(
            json.dumps(
                {"signal": 9, "pid": pid, "launch": initial["launch"], "executable": executable, "remaining_pids": []},
                indent=2,
            )
        )
        for index, stage in enumerate(RELAUNCH_CHECKPOINTS, 1):
            wait(lambda: checkpoint_ready(handshake, stage), 140, stage)
            require(not running(udid), "ordinary relaunch requires the prior process to exit")
            label, new_pid = sim("launch", udid, BUNDLE).rsplit(": ", 1)
            require(label == BUNDLE and new_pid.isdigit() and int(new_pid) != pid, "unexpected ordinary launch")

            def admitted():
                for path in receipts.glob("*-Admitted.json"):
                    event = validate_event(read_event(path))
                    if event["pid"] == int(new_pid):
                        return path, event
                errors = [read_event(path) for path in receipts.glob("*-Error.json")]
                require(not errors, f"fixture admission failed: {errors}")
                return None

            path, event = wait(admitted, 60, "ordinary admission")
            require(running(udid) == [event["pid"]], "admitted process already exited")
            admissions.append(event)
            relaunches[stage] = {"pid": int(new_pid), "launch": event["launch"], "admission_sha256": digest(path)}
            observe("relaunch-" + str(index))
            release_test(stage)
    returncode = proc.wait(timeout=180)
    require(returncode == 0, f"installed XCTest exited {returncode}")
    observe("completion")
    after = journal_transactions(udid)
    (folder / "install-after.log").write_text("\n".join(after) + "\n")
    require(tx == after, "target installation transaction during measured case")
    return data, before, live, admissions


def trial(udid, binary, runfile, directory, nonce, source, point, views):
    token = str(uuid.uuid4())
    expected_data = "A" if point in {"Prepared", "Renamed"} else "B"
    identity = WARM_TEST if point == "Warm" else TEST
    with runfile.open("rb") as stream:
        plan = plistlib.load(stream)
    if "TestConfigurations" in plan:
        targets = [t for cfg in plan["TestConfigurations"] for t in cfg["TestTargets"]]
    else:
        targets = [t for t in plan.values() if isinstance(t, dict)]
    ui, = [t for t in targets if t.get("BlueprintName") == "WorkeeperUITests" or t.get("IsUITestBundle")]
    ui.setdefault("EnvironmentVariables", {}).update(
        EXPECTED_DATASET=expected_data,
        PHASE_NINE_NONCE=nonce,
        PHASE_NINE_SOURCE=source,
        PHASE_NINE_CASE=token,
        PHASE_NINE_POINT=point,
    )
    specific = runfile.with_name(point + "-" + nonce + ".xctestrun")
    with specific.open("xb") as stream:
        plistlib.dump(plan, stream)
    result = directory / "Recovery.xcresult"
    args = [
        "xcodebuild",
        "-xctestrun",
        str(specific),
        "-destination",
        f"platform=iOS Simulator,id={udid}",
        "-destination-timeout",
        str(STARTUP_SECONDS),
        "-parallel-testing-enabled",
        "NO",
        "-only-testing:" + identity,
        "-resultBundlePath",
        str(result.absolute()),
    ]
    if point != "Warm":
        args.extend(["-collect-test-diagnostics", "never"])
    args.append("test-without-building")
    info = plistlib.loads((binary / "Info.plist").read_bytes())
    require(info["CFBundleIdentifier"] == BUNDLE, "wrong build product")
    (directory / "command.json").write_text(json.dumps(args))
    shutil.copyfile(specific, directory / "case.xctestrun")
    wait_for_destination(udid, specific, directory, time.monotonic() + STARTUP_SECONDS)
    started = time.monotonic()
    with (directory / "test.log").open("x") as log:
        proc = subprocess.Popen(args, stdout=log, stderr=subprocess.STDOUT)
        try:
            data, before, live, admissions = coordinate(
                proc,
                directory,
                udid,
                nonce,
                token,
                source,
                point,
                binary / info["CFBundleExecutable"],
                started,
            )
        finally:
            for sig, timeout in ((signal.SIGINT, 60), (signal.SIGKILL, 10)):
                if proc.poll() is not None:
                    break
                try:
                    proc.send_signal(sig)
                    proc.wait(timeout=timeout)
                except (OSError, subprocess.TimeoutExpired) as error:
                    print(f"xcodebuild cleanup after {sig.name}: {error}", file=log, flush=True)
            (directory / "xcode-exit.json").write_text(json.dumps(proc.poll()))
    summary, hierarchy = views(result, directory)
    observed = validate(summary, hierarchy, udid, required={identity})
    require(set(observed) == {identity}, "unrelated installed recovery test")
    receipts = directory / "observations"
    shutil.copytree(data / "Library/Caches/PhaseNine", receipts, symlinks=True)
    events = [read_event(p) for p in receipts.glob("*.json") if p.name != "installation.json"]
    launches = validate_launches(point, before["launch"], events)
    sample = read_event(directory / "barrier.json")
    require(isinstance(sample, dict), "missing barrier sample")
    if point == "Warm":
        serving = read_event(receipts / "Serving.json")
        require(serving is not None and serving["source_tree"] == source, "missing warm terminal")
        live = row_sets(data / "Library/Application Support/Workeeper/app.db", nonce)
        require(live == expected(["B"], nonce), "warm swap did not install B")
        launch, = (read_event(q) for q in receipts.glob("*-Launch.json"))
        timeout = read_event(receipts / "LeaseTimedOut.json")
        successor = read_event(receipts / "SuccessorAdmitted.json")
        case = {"barrier": serving, "timeout": timeout, "successor": successor, "live_rows": live}
        validate_barrier_sample(point, case, sample, nonce)
        require(
            launch["pid"] == serving["pid"] and launch["launch"] == serving["launch"],
            "warm proof crossed a process boundary",
        )
        require(
            timeout and successor and timeout["pid"] == successor["pid"] == serving["pid"]
            and timeout["launch"] == successor["launch"] == serving["launch"],
            "warm swap lacks admission evidence",
        )
        validate_warm_observations(case, events)
        return case
    require(read_event(receipts / (point + ".json")) == before, "barrier differs from raw fixture receipt")
    deliveries = [read_event(q) for q in receipts.glob("*-Delivered.json")]
    first, = deliveries
    require(len(admissions) == len(list(receipts.glob("*-Admitted.json"))) == 3, "XCTest did not prove three normal admissions")
    recovered, intermediate, post_write = admissions
    require(
        first["launch"] == recovered["launch"] and first["pid"] == recovered["pid"],
        "delivery and admission belong to different launches",
    )
    require(
        first["prior_undo"] == recovered["prior_undo"] == post_write["prior_undo"],
        "active pointer changed across normal relaunch",
    )
    if expected_data == "A":
        require(first["owner"] not in {before["owner"], before["prior_undo"]}, "compensation reused restore owner")
    else:
        require(first["owner"] == before["owner"], "committed terminal has another owner")
    support = data / "Library/Application Support"
    active_labels = ["P"] if expected_data == "A" else ["A", "Late A"]
    undo = support / "WorkeeperInstallation" / ("undo_" + first["prior_undo"] + ".db")
    require(row_sets(undo, nonce) == expected(active_labels, nonce), "active undo contains a different dataset")
    case = {
        "barrier": before,
        "relaunch": first,
        "post_write": post_write,
        "intermediate_launch": intermediate,
        "signal": 9,
        "exit_observed": True,
        "live_rows_before_kill": live,
        "observed_pre_kill": "A" if point == "Prepared" else "B",
        "observed_recovery": expected_data,
        "active_undo": first["prior_undo"],
        "terminal": first["phase"],
        "terminal_owner": first["owner"],
        "late_write_present": expected_data == "A",
        "post_write_survived": True,
    }
    validate_barrier_sample(point, case, sample, nonce)
    validate_recovery_observations(case, events)
    measured = read_event(directory / "deployment.json")
    require(isinstance(measured, dict), "missing measured deployment")
    require(
        measured.get("point") == point and measured.get("case_nonce") == token and measured.get("nonce") == nonce
        and measured.get("source_tree") == source and measured.get("bundle") == BUNDLE and measured.get("udid") == udid,
        "wrong measured deployment",
    )
    validate_relaunch_checkpoints(case, receipts, measured.get("relaunches"))
    for event in admissions:
        require(
            event["launch"] in launches and launches[event["launch"]]["pid"] == event["pid"],
            "admission differs from launch",
        )
    return case
