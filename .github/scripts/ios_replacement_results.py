"""Validate independent process and dataset observations from the installed fixture."""
import json
from pathlib import Path
import re
import uuid

from ios_app_results import require
from kmp_native_evidence import digest

POINTS = {"Prepared": ("Prepared", "A", "A"), "Renamed": ("Prepared", "B", "A"),
          "Committed": ("Committed", "B", "B"), "Delivered": ("Finalized", "B", "B")}
RELAUNCH_CHECKPOINTS = {
    "deployed": "relaunch",
    "post-acknowledgement": "intermediate_launch",
    "post-write": "post_write",
}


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
        require(case["observed_pre_kill"] == installed and case["observed_recovery"] == recovered,
                "dataset differs from durable phase")
        check_ids([before["owner"], before["prior_undo"]], "restore owner")
        require(case["active_undo"] == (before["owner"] if recovered == "B" else before["prior_undo"]),
                "wrong undo owner after process loss")
        require(case["terminal"] == ("RestoreSucceeded" if recovered == "B" else "RestoreFailed"),
                "wrong terminal origin")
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
    from ios_replacement_crashes import expected

    before, measured = case["barrier"], sample["barrier"]
    check_ids([before["owner"], before["prior_undo"]], "restore owner")
    if point == "Warm":
        # The collector reads Serving again after XCTest resumes.
        check_ids([measured["receipt"]], "warm barrier receipt")
        require(measured == dict(before, receipt=measured["receipt"]), "barrier receipt differs")
        require(measured["barrier"] == "Serving" and measured["phase"] == "B", "wrong warm serving barrier")
    else:
        require(measured == before, "barrier receipt differs")
    rows = expected(["A", "Late A"] if point == "Prepared" else ["B"], nonce)
    summary = case["live_rows"] if point == "Warm" else case["live_rows_before_kill"]
    require(sample["live_rows"] == summary == [list(row) for row in rows], "barrier SQL rows differ")


def validate_launches(point, initial, events):
    observed = [event for event in events if event["barrier"] == "Launch"]
    launches = {event["launch"]: event for event in observed}
    require(len(observed) == len(launches) == (1 if point == "Warm" else 4) and initial in launches,
            "missing independent launches")
    for launch, event in launches.items():
        phase = "Fixture" if launch == initial else "Normal"
        require(event["phase"] == phase and event["owner"] == event["prior_undo"] == "",
                "wrong launch role")
    return launches


def validate_warm_observations(case, events):
    serving, timeout, successor = (case[key] for key in ("barrier", "timeout", "successor"))
    require([event for event in events if event["barrier"] == "LeaseTimedOut"] == [timeout] and
            [event for event in events if event["barrier"] == "SuccessorAdmitted"] == [successor],
            "incomplete warm ownership proof")
    check_ids([serving["owner"], serving["prior_undo"], timeout["owner"]], "warm restore owner")
    require(timeout["prior_undo"] == successor["prior_undo"] == serving["prior_undo"] and
            successor["owner"] == serving["owner"], "wrong warm admission owner")
    generations = re.fullmatch(r"([1-9][0-9]*)/([1-9][0-9]*)", successor["phase"])
    require(generations and generations[1] == timeout["phase"] and generations[1] != generations[2],
            "wrong warm admission generations")


def validate_recovery_observations(case, events):
    before, delivered = case["barrier"], case["relaunch"]
    deliveries = [event for event in events if event["barrier"] == "Delivered" and event != before]
    require(deliveries == [delivered], "missing raw terminal delivery")
    require(delivered["phase"] == case["terminal"] and delivered["owner"] == case["terminal_owner"] and
            delivered["prior_undo"] == case["active_undo"], "terminal differs from raw delivery")
    if case["terminal"] == "RestoreFailed":
        check_ids([delivered["owner"]], "compensation owner")
        require(delivered["owner"] not in (before["owner"], before["prior_undo"]), "compensation reused restore owner")
    else:
        require(delivered["owner"] == before["owner"], "committed terminal has another owner")
    admissions = [event for event in events if event["barrier"] == "Admitted"]
    intermediate, post_write = case["intermediate_launch"], case["post_write"]
    expected = {delivered["launch"], intermediate["launch"], post_write["launch"]}
    require(len(admissions) == len(expected) == 3 and before["launch"] not in expected and
            {event["launch"] for event in admissions} == expected and intermediate in admissions and
            post_write in admissions, "missing raw recovery launch")
    require(all(event["prior_undo"] == case["active_undo"] for event in admissions),
            "active undo differs from raw admission")
    finalized = [event for event in events if event["barrier"] == "Finalized"]
    if before["barrier"] == "Delivered":
        require(not finalized, "terminal finalized again after delivery")
    else:
        require(len(finalized) == 1 and
                finalized[0] == dict(delivered, barrier="Finalized", receipt=finalized[0]["receipt"]),
                "finalization differs from raw delivery")


def validate_relaunch_checkpoints(case, raw, relaunches):
    require(isinstance(relaunches, dict) and relaunches.keys() == RELAUNCH_CHECKPOINTS.keys(),
            "missing ordered relaunch checkpoints")
    for stage, role in RELAUNCH_CHECKPOINTS.items():
        event, observed = case[role], relaunches[stage]
        require(event["launch"] == observed["launch"] and event["pid"] == observed["pid"],
                f"recovery launch differs at {stage}")
        check_ids([event["launch"]], "recovery launch")
        path = raw / (event["launch"] + "-Admitted.json")
        require(path.is_file() and not path.is_symlink() and digest(path) == observed["admission_sha256"],
                f"raw admission differs at {stage}")
        admission = json.loads(path.read_bytes())
        require(admission["barrier"] == "Admitted" and admission["pid"] == observed["pid"] and
                admission["launch"] == observed["launch"], f"raw admission differs at {stage}")


def validate_replacement_archive(root, source):
    from ios_app_results import replay_bundle, validate, validate_embed
    from ios_replacement_crashes import TEST, WARM_TEST, BUNDLE

    data = json.loads((root / "run.json").read_text())
    nonce = data["nonce"]
    check_ids([nonce], "nonce")
    require(data["source_tree"] == source, "wrong replacement source")
    require(data["build"] == validate_embed((root / "build.log").read_text()), "replacement build mismatch")
    cases = data["cases"]
    require(set(cases) == {"Warm", *POINTS}, "missing replacement case")
    validate_crash_cases({point: cases[point] for point in POINTS}, source, BUNDLE, nonce)
    devices, pids, ids, tokens = set(), set(), set(), set()
    for point, case in cases.items():
        folder = root / point
        require(json.loads((folder / "case.json").read_text()) == case, "case differs from archived observation")
        raw = folder / "observations"
        before = case["barrier"]
        require(json.loads((raw / (("Serving" if point == "Warm" else point) + ".json")).read_text()) == before,
                "barrier differs from raw fixture receipt")
        validate_barrier_sample(point, case, json.loads((folder / "barrier.json").read_text()), nonce)
        udid = before["udid"]
        require(udid not in devices, "reused crash simulator")
        devices.add(udid)
        deployment = json.loads((folder / "deployment.json").read_text())
        token = deployment["case_nonce"]
        check_ids([token], "case nonce")
        require(token not in tokens, "reused case nonce")
        tokens.add(token)
        require(deployment["point"] == point and deployment["bundle"] == BUNDLE and deployment["nonce"] == nonce and
                deployment["udid"] == udid and deployment["source_tree"] == source, "wrong measured deployment")
        baseline = deployment["baseline"]
        require(udid in Path(baseline["container"]).parts and udid in Path(baseline["executable"]).parts and
                all(baseline[field] > 0 for field in ("container_inode", "bundle_inode", "executable_inode")),
                "invalid baseline deployment")
        stages = ["baseline", "barrier"]
        if point != "Warm":
            stages.extend(["exit", "relaunch-1", "relaunch-2", "relaunch-3"])
            kill = json.loads((folder / "kill.json").read_text())
            require(kill == {"signal": 9, "pid": before["pid"], "launch": before["launch"],
                             "executable": baseline["executable"], "remaining_pids": []}, "wrong external kill")
        stages.append("completion")
        require(list(deployment["observations"]) == stages, "missing measured deployment checkpoint")
        for stage in stages:
            require_same_deployment(baseline, deployment["observations"][stage])
        installations = (folder / "install-before.log").read_text()
        require(f"TransactionLog] {BUNDLE}/" in installations and "Success (End) : Install (New)" in installations and
                (folder / "install-after.log").read_text() == installations, "target installation transaction changed")
        require(json.loads((folder / "xcode-exit.json").read_text()) == 0, "installed XCTest failed")
        identifier = WARM_TEST if point == "Warm" else TEST
        result, tests = replay_bundle(folder, "Recovery.xcresult")
        require(validate(result, tests, udid, required={identifier}) == {identifier: "Passed"},
                "installed replacement oracle missing")
        events = [json.loads(p.read_text()) for p in raw.glob("*.json") if p.name != "installation.json"]
        require(before in events and events, "missing raw barrier")
        launches = validate_launches(point, before["launch"], events)
        for event in events:
            require(event["source_tree"] == source and event["nonce"] == nonce and event["udid"] == udid and
                    event["bundle"] == BUNDLE and event["case_nonce"] == token, "raw event belongs to another installation")
            require(event["container"] == baseline["container"], "data-container path mismatch")
            require(event["launch"] in launches and launches[event["launch"]]["pid"] == event["pid"],
                    "event from another process")
            require(event["receipt"] not in ids, "reused raw receipt")
            ids.add(event["receipt"])
        for launch in launches.values():
            require(launch["pid"] not in pids, "reused raw launch PID")
            pids.add(launch["pid"])
        if point == "Warm":
            validate_warm_observations(case, events)
        else:
            validate_recovery_observations(case, events)
            validate_relaunch_checkpoints(case, raw, deployment.get("relaunches"))
