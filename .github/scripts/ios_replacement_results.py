"""Validate independent process and dataset observations from the installed fixture."""
from pathlib import Path
import uuid

from ios_app_results import require

POINTS = {"Prepared": ("Prepared", "A", "A"), "Renamed": ("Prepared", "B", "A"),
          "Committed": ("Committed", "B", "B")}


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
        require(case["signal"] == 9 and case["exit_observed"] and case["post_write_survived"],
                "missing process exit or durable post-recovery write")
        require(case["late_write_present"] == (recovered == "A"), "late-write sentinel mismatch")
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


def validate_replacement_archive(root, source):
    import json
    from ios_app_results import replay_bundle, validate, validate_embed
    from ios_replacement_crashes import TEST, WARM_TEST, BUNDLE, expected

    data = json.loads((root / "run.json").read_text())
    nonce = data["nonce"]
    check_ids([nonce], "nonce")
    require(data["source_tree"] == source, "wrong replacement source")
    require(data["build"] == validate_embed((root / "build.log").read_text()), "replacement build mismatch")
    cases = data["cases"]
    require(set(cases) == {"Warm", "Prepared", "Renamed", "Committed", "Delivered"}, "missing replacement case")
    validate_crash_cases({point: cases[point] for point in POINTS}, source, BUNDLE, nonce)
    devices, pids, ids, tokens = set(), set(), set(), set()
    for point, case in cases.items():
        folder = root / point
        require(json.loads((folder / "case.json").read_text()) == case, "case differs from archived observation")
        raw = folder / "observations"
        before = case["barrier"]
        require(json.loads((raw / (("Serving" if point == "Warm" else point) + ".json")).read_text()) == before,
                "barrier differs from raw fixture receipt")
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
        launches = {e["launch"]: e for e in events if e["barrier"] == "Launch"}
        require(len(launches) == (1 if point == "Warm" else 4), "missing independent launches")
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
            require(case["timeout"] in events and case["successor"] in events, "incomplete warm ownership proof")
            require(case["live_rows"] == [list(row) for row in expected(["B"], nonce)], "warm data differs")
        else:
            require(case["relaunch"] in events and case["post_write"] in events and case["intermediate_launch"] in events,
                    "missing raw recovery launch")
            required_rows = ["A", "Late A"] if point == "Prepared" else ["B"]
            require(case["live_rows_before_kill"] == [list(row) for row in expected(required_rows, nonce)],
                    "wrong pre-kill dataset")
            if point == "Delivered":
                require(case["terminal_owner"] == before["owner"] and case["active_undo"] == before["owner"] and
                        case["terminal"] == "RestoreSucceeded" and case["exit_observed"] and case["signal"] == 9,
                        "interrupted delivery did not replay the finalized owner")
