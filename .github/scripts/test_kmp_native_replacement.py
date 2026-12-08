import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
import uuid

from ios_replacement_crashes import BUNDLE, TEST, WARM_TEST, expected
from ios_replacement_mutations import CONTROLS, validate_mutations
from ios_replacement_results import (
    POINTS, validate_barrier_sample, validate_crash_cases, validate_launches, validate_recovery_observations,
    validate_relaunch_checkpoints, validate_replacement_archive, validate_warm_observations,
)
from kmp_native_evidence import chdir


def unique():
    return str(uuid.uuid4())


def write_json(path, value):
    path.write_text(json.dumps(value))


def write_archive_case(folder, tree, nonce, first_pid):
    point, udid = folder.name, unique()
    raw = folder / "observations"
    raw.mkdir(parents=True)
    container = "/owned/" + udid + "/Application"
    baseline = dict(container=container, executable=container + "/Workeeper", executable_inode=3,
                    bundle_inode=2, container_inode=1)
    identity = dict(source_tree=tree, nonce=nonce, case_nonce=unique(), udid=udid, bundle=BUNDLE)

    def event(process, barrier, phase, owner="", prior_undo="", filename=None):
        data = dict(identity, **process, container=container, barrier=barrier, phase=phase, owner=owner,
                    prior_undo=prior_undo, receipt=unique())
        write_json(raw / (filename or f"{process['launch']}-{barrier}.json"), data)
        return data

    def launch(offset):
        process = dict(pid=first_pid + offset, launch=unique())
        event(process, "Launch", "Fixture" if offset == 0 else "Normal")
        return process

    initial, owner, prior = launch(0), unique(), unique()
    stages, checkpoints = ["baseline", "barrier"], {}
    rows = expected(["A", "Late A"] if point == "Prepared" else ["B"], nonce)
    if point == "Warm":
        before = event(initial, "Serving", "B", owner, prior, "Serving.json")
        case = dict(barrier=before, live_rows=rows,
                    timeout=event(initial, "LeaseTimedOut", "2", unique(), prior),
                    successor=event(initial, "SuccessorAdmitted", "2/3", owner, prior))
    else:
        phase, live, recovered = POINTS[point]
        before = event(initial, point, phase, owner, prior, point + ".json")
        active = owner if recovered == "B" else prior
        terminal = "RestoreSucceeded" if recovered == "B" else "RestoreFailed"
        terminal_owner = owner if recovered == "B" else unique()
        write_json(folder / "kill.json", dict(initial, signal=9, executable=baseline["executable"], remaining_pids=[]))
        stages.extend(["exit", "relaunch-1", "relaunch-2", "relaunch-3"])
        recovered_process = launch(1)
        delivery = event(recovered_process, "Delivered", terminal, terminal_owner, active)
        if point != "Delivered":
            event(recovered_process, "Finalized", terminal, terminal_owner, active)
        admissions = []
        for stage, process in zip(("deployed", "post-acknowledgement", "post-write"),
                                  (recovered_process, launch(2), launch(3))):
            receipt = event(process, "Admitted", "1", prior_undo=active)
            admissions.append(receipt)
            payload = (raw / (process["launch"] + "-Admitted.json")).read_bytes()
            checkpoints[stage] = dict(process, admission_sha256=hashlib.sha256(payload).hexdigest())
        case = dict(barrier=before, live_rows_before_kill=rows, relaunch=delivery, intermediate_launch=admissions[1],
                    post_write=admissions[2], observed_pre_kill=live, observed_recovery=recovered, active_undo=active,
                    terminal=terminal, terminal_owner=terminal_owner, signal=9, exit_observed=True,
                    post_write_survived=True, late_write_present=recovered == "A")
    write_json(folder / "barrier.json", dict(barrier=before, live_rows=rows))
    write_json(folder / "deployment.json", dict(identity, baseline=baseline, point=point, relaunches=checkpoints,
                                               observations=dict.fromkeys(stages + ["completion"], baseline)))
    for name in ("install-before.log", "install-after.log"):
        (folder / name).write_text(f"TransactionLog] {BUNDLE}/ Success (End) : Install (New)\n")
    write_json(folder / "case.json", case)
    write_json(folder / "xcode-exit.json", 0)
    device = dict(deviceId=udid, architecture="arm64", platform="iOS Simulator")
    test = WARM_TEST if point == "Warm" else TEST
    test_node = dict(nodeType="Test Case", result="Passed", nodeIdentifierURL="test://com.apple.xcode/Workeeper/" + test)
    bundle = folder / "Recovery.xcresult"
    bundle.mkdir()
    for view, data in (
        ("summary", dict(devicesAndConfigurations=[{"device": device}], result="Passed", totalTestCount=1,
                         passedTests=1, failedTests=0, expectedFailures=0, skippedTests=0)),
        ("tests", dict(devices=[device], testNodes=[test_node])),
    ):
        write_json(folder / (view + ".json"), data)
        write_json(bundle / (view + ".json"), data)
    return case


class CrashEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.tree, self.bundle, self.nonce = "a" * 40, "io.github.stslex.workeeper.dev", unique()
        self.cases = {}
        for index, (point, (phase, live, recovered)) in enumerate(POINTS.items()):
            device, owner, prior = unique(), unique(), unique()
            def event(offset):
                return {"launch": unique(), "receipt": unique(), "pid": 100 + 3 * index + offset,
                        "source_tree": self.tree, "nonce": self.nonce, "udid": device, "bundle": self.bundle,
                        "container": "/owned/" + device + "/Application"}
            before = dict(event(0), owner=owner, prior_undo=prior, phase=phase, barrier=point)
            self.cases[point] = {"barrier": before, "relaunch": event(1), "post_write": event(2),
                                 "observed_pre_kill": live, "observed_recovery": recovered,
                                 "active_undo": owner if recovered == "B" else prior,
                                 "terminal": "RestoreSucceeded" if recovered == "B" else "RestoreFailed",
                                 "signal": 9, "exit_observed": True, "post_write_survived": True,
                                 "late_write_present": recovered == "A"}

    def verify(self):
        validate_crash_cases(self.cases, self.tree, self.bundle, self.nonce)

    def test_all_four_process_kill_cases_are_required(self):
        self.verify()
        for point in ("Prepared", "Renamed", "Committed", "Delivered"):
            remaining = {name: case for name, case in self.cases.items() if name != point}
            with self.subTest(point=point), self.assertRaisesRegex(ValueError, "missing durable crash case"):
                validate_crash_cases(remaining, self.tree, self.bundle, self.nonce)

    def test_interrupted_delivery_retains_b_and_the_followup_write(self):
        case = self.cases["Delivered"]
        case.update(observed_pre_kill="B", observed_recovery="B", late_write_present=False, post_write_survived=True)
        self.verify()
        for changes, reason in (
            ({"observed_pre_kill": "A"}, "dataset differs from durable phase"),
            ({"observed_recovery": "A"}, "dataset differs from durable phase"),
            ({"post_write_survived": False}, "missing durable post-recovery write"),
            ({"observed_recovery": "A", "post_write_survived": False}, "dataset differs from durable phase"),
            ({"late_write_present": True}, "late-write sentinel mismatch"),
        ):
            with self.subTest(changes=changes), patch.dict(case, changes):
                with self.assertRaisesRegex(ValueError, reason):
                    self.verify()

    def test_summary_launch_roles_match_each_external_checkpoint(self):
        case = self.cases["Delivered"]
        case["intermediate_launch"] = dict(case["post_write"], pid=404, launch=unique())
        checkpoints = {}
        with TemporaryDirectory() as directory:
            raw = Path(directory)
            for stage, role in (("deployed", "relaunch"), ("post-acknowledgement", "intermediate_launch"),
                                ("post-write", "post_write")):
                event = case[role]
                payload = json.dumps(dict(event, barrier="Admitted")).encode()
                (raw / (event["launch"] + "-Admitted.json")).write_bytes(payload)
                checkpoints[stage] = {"launch": event["launch"], "pid": event["pid"],
                                      "admission_sha256": hashlib.sha256(payload).hexdigest()}
            validate_relaunch_checkpoints(case, raw, checkpoints)
            validate_relaunch_checkpoints(case, raw, dict(reversed(checkpoints.items())))
            swapped = dict(case, intermediate_launch=case["post_write"], post_write=case["intermediate_launch"])
            with self.assertRaisesRegex(ValueError, "^recovery launch differs at post-acknowledgement$"):
                validate_relaunch_checkpoints(swapped, raw, checkpoints)
            for field, altered in (("pid", case["intermediate_launch"]["pid"]), ("launch", unique())):
                with self.subTest(field=field), patch.dict(checkpoints["post-write"], {field: altered}):
                    with self.assertRaisesRegex(ValueError, "^recovery launch differs at post-write$"):
                        validate_relaunch_checkpoints(case, raw, checkpoints)
            with patch.dict(checkpoints["post-write"], admission_sha256="0" * 64):
                with self.assertRaisesRegex(ValueError, "^raw admission differs at post-write$"):
                    validate_relaunch_checkpoints(case, raw, checkpoints)
            del checkpoints["post-write"]
            with self.assertRaisesRegex(ValueError, "^missing ordered relaunch checkpoints$"):
                validate_relaunch_checkpoints(case, raw, checkpoints)

    def test_archive_rejects_delivered_launch_swap_in_both_summaries(self):
        def xcresult_view(command):
            view, bundle = command[4], Path(command[-1])
            return (bundle / (view + ".json")).read_bytes()

        with TemporaryDirectory() as directory, patch("ios_app_results.subprocess.check_output", xcresult_view):
            root = Path(directory)
            build = "300 actionable tasks: 300 executed"
            (root / "build.log").write_text(
                "Workeeper Gradle :app:ios:embedAndSignAppleFrameworkForXcode --rerun-tasks --no-build-cache "
                "--no-configuration-cache\n> Task :app:ios:linkDebugFrameworkIosSimulatorArm64\n"
                "> Task :app:ios:assembleDebugAppleFrameworkForXcodeIosSimulatorArm64\n"
                "> Task :app:ios:syncComposeResourcesForIos\n" + build + "\n"
            )
            cases = {point: write_archive_case(root / point, self.tree, self.nonce, 100 + 4 * index)
                     for index, point in enumerate(("Warm", *POINTS))}
            run = dict(source_tree=self.tree, nonce=self.nonce, build=build, cases=cases)
            write_json(root / "run.json", run)
            validate_replacement_archive(root, self.tree)

            delivered = cases["Delivered"]
            delivered.update(intermediate_launch=delivered["post_write"], post_write=delivered["intermediate_launch"])
            write_json(root / "Delivered/case.json", delivered)
            write_json(root / "run.json", run)
            with self.assertRaisesRegex(ValueError, "^recovery launch differs at post-acknowledgement$"):
                validate_replacement_archive(root, self.tree)

    def test_barrier_receipt_cannot_be_reused_for_normal_launch(self):
        case = self.cases["Committed"]
        case["relaunch"]["receipt"] = case["barrier"]["receipt"]
        with self.assertRaisesRegex(ValueError, "duplicate receipt"):
            self.verify()

    def test_reused_pid_rejected_if_receipts_differ(self):
        self.cases["Renamed"]["post_write"]["pid"] = self.cases["Prepared"]["barrier"]["pid"]
        with self.assertRaisesRegex(ValueError, "reused crash process"):
            self.verify()

    def test_sibling_revision_cannot_supply_a_recovery_result(self):
        self.cases["Prepared"]["relaunch"]["source_tree"] = "b" * 40
        with self.assertRaisesRegex(ValueError, "wrong crash source"):
            self.verify()

    def test_changed_post_launch_container_fails_even_with_same_bundle_and_nonce(self):
        self.verify()
        self.cases["Committed"]["relaunch"]["container"] += "-moved"
        with self.assertRaisesRegex(ValueError, "^data-container path mismatch$"):
            self.verify()

    def test_post_rename_prepared_needs_real_installed_b(self):
        self.cases["Renamed"]["observed_pre_kill"] = "A"
        with self.assertRaisesRegex(ValueError, "dataset differs"):
            self.verify()

    def test_pre_kill_sql_must_match_the_observed_barrier_and_the_case(self):
        rows = [list(row) for row in expected(["B"], self.nonce)]
        case = dict(self.cases["Renamed"], live_rows_before_kill=rows)
        sample = {"barrier": case["barrier"].copy(), "live_rows": rows}
        validate_barrier_sample("Renamed", case, sample, self.nonce)
        sample["live_rows"] = [list(row) for row in expected(["A", "Late A"], self.nonce)]
        with self.assertRaisesRegex(ValueError, "barrier SQL rows differ"):
            validate_barrier_sample("Renamed", case, sample, self.nonce)
        sample["live_rows"] = rows
        sample["barrier"]["pid"] += 1
        with self.assertRaisesRegex(ValueError, "barrier receipt differs"):
            validate_barrier_sample("Renamed", case, sample, self.nonce)

    def test_warm_sample_can_have_a_new_receipt_in_the_same_serving_process(self):
        rows = [list(row) for row in expected(["B"], self.nonce)]
        serving = dict(self.cases["Committed"]["barrier"], barrier="Serving", phase="B", case_nonce=unique())
        case = {"barrier": serving, "live_rows": rows}
        sample = {"barrier": dict(serving, receipt=unique()), "live_rows": rows}
        validate_barrier_sample("Warm", case, sample, self.nonce)
        sample["barrier"]["launch"] = unique()
        with self.assertRaisesRegex(ValueError, "barrier receipt differs"):
            validate_barrier_sample("Warm", case, sample, self.nonce)

    def test_delivered_owner_type_and_undo_must_agree_with_recovery_receipts(self):
        case = self.cases["Prepared"]
        owner = unique()
        delivered = dict(case["relaunch"], barrier="Delivered", owner=owner, phase="RestoreFailed",
                         prior_undo=case["active_undo"])
        admissions = [dict(barrier="Admitted", launch=launch, prior_undo=case["active_undo"])
                      for launch in (delivered["launch"], unique(), case["post_write"]["launch"])]
        case.update(relaunch=delivered, terminal_owner=owner, intermediate_launch=admissions[1], post_write=admissions[2])
        finalized = dict(delivered, barrier="Finalized", receipt=unique())
        events = [delivered, finalized, *admissions]
        validate_recovery_observations(case, events)
        for key in ("terminal_owner", "terminal", "active_undo"):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "terminal differs from raw delivery"):
                validate_recovery_observations(dict(case, **{key: "altered"}), events)
        for previous in (case["barrier"]["owner"], case["barrier"]["prior_undo"]):
            replay = dict(delivered, owner=previous)
            with self.subTest(previous=previous), self.assertRaisesRegex(ValueError, "compensation reused restore owner"):
                validate_recovery_observations(dict(case, relaunch=replay, terminal_owner=previous), [replay, *admissions])
        admissions[0]["prior_undo"] = case["barrier"]["owner"]
        with self.assertRaisesRegex(ValueError, "active undo differs from raw admission"):
            validate_recovery_observations(case, events)

    def test_only_initial_launch_may_run_the_fixture(self):
        launches = [dict(barrier="Launch", launch=unique(), phase=phase, owner="", prior_undo="")
                    for phase in ("Fixture", "Normal", "Normal", "Normal")]
        initial = launches[0]["launch"]
        validate_launches("Committed", initial, launches)
        for index in range(len(launches)):
            altered = launches.copy()
            altered[index] = dict(launches[index], phase="Normal" if index == 0 else "Fixture")
            with self.subTest(index=index), self.assertRaisesRegex(ValueError, "wrong launch role"):
                validate_launches("Committed", initial, altered)

    def test_committed_finalization_and_delivery_must_share_an_outcome(self):
        case = self.cases["Committed"]
        owner = case["barrier"]["owner"]
        delivered = dict(case["relaunch"], barrier="Delivered", phase="RestoreSucceeded", owner=owner, prior_undo=owner)
        finalized = dict(delivered, barrier="Finalized", receipt=unique())
        admissions = [dict(barrier="Admitted", launch=launch, prior_undo=owner)
                      for launch in (delivered["launch"], unique(), case["post_write"]["launch"])]
        case.update(relaunch=delivered, terminal_owner=owner, intermediate_launch=admissions[1], post_write=admissions[2])
        events = [delivered, *admissions]
        validate_recovery_observations(case, [finalized, *events])
        for key in ("owner", "prior_undo", "phase", "launch", "pid"):
            altered = dict(finalized, **{key: "altered"})
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "finalization differs from raw delivery"):
                validate_recovery_observations(case, [altered, *events])
        case["barrier"] = dict(case["barrier"], barrier="Delivered")
        validate_recovery_observations(case, events)
        with self.assertRaisesRegex(ValueError, "terminal finalized again after delivery"):
            validate_recovery_observations(case, [finalized, *events])

    def test_warm_requires_the_distinct_timeout_and_successor_receipts(self):
        serving = dict(self.cases["Committed"]["barrier"], barrier="Serving", phase="B")
        timeout = dict(serving, barrier="LeaseTimedOut", phase="2", owner=unique(), receipt=unique())
        successor = dict(serving, barrier="SuccessorAdmitted", phase="2/3", receipt=unique())
        case = dict(barrier=serving, timeout=timeout, successor=successor)
        validate_warm_observations(case, [serving, timeout, successor])
        with self.assertRaisesRegex(ValueError, "incomplete warm ownership proof"):
            validate_warm_observations(dict(case, timeout=serving, successor=serving), [serving])
        for changes, reason in (({"owner": timeout["owner"]}, "wrong warm admission owner"),
                                ({"prior_undo": serving["owner"]}, "wrong warm admission owner"),
                                ({"phase": "2/2"}, "wrong warm admission generations"),
                                ({"phase": "1/3"}, "wrong warm admission generations")):
            altered = dict(successor, **changes)
            with self.subTest(changes=changes), self.assertRaisesRegex(ValueError, reason):
                validate_warm_observations(dict(case, successor=altered), [serving, timeout, altered])


class MutationArchiveTest(unittest.TestCase):
    def test_reads_mutation_bytes_from_the_requested_tree_outside_the_checkout(self):
        checkout = Path(__file__).resolve().parents[2]
        source, identity, assertion, find, replace = CONTROLS["admission"]
        tree = subprocess.check_output(
            ["git", "rev-parse", f"HEAD:{source.parent.as_posix()}"], cwd=checkout, text=True,
        ).strip()
        original = subprocess.check_output(["git", "show", f"HEAD:{source.as_posix()}"], cwd=checkout)
        digest = hashlib.sha256(original).hexdigest()
        info = {"tree": tree, "path": source.name, "before": digest, "restored": digest,
                "mutated": hashlib.sha256(original.replace(find.encode(), replace.encode())).hexdigest()}
        control = (Path(source.name), identity, assertion, find, replace)
        with TemporaryDirectory() as directory, chdir(directory), patch.dict(CONTROLS, {"admission": control}, clear=True):
            folder = Path("archive/admission")
            folder.mkdir(parents=True)
            receipt = folder / "source.json"
            receipt.write_text(json.dumps(info))
            with patch("ios_replacement_mutations.report") as reports:
                validate_mutations(folder.parent, tree)
                self.assertEqual(reports.call_count, 3)
                info["restored"] = hashlib.sha256(original + b"changed").hexdigest()
                receipt.write_text(json.dumps(info))
                with self.assertRaisesRegex(ValueError, "incorrect mutant or restoration"):
                    validate_mutations(folder.parent, tree)
