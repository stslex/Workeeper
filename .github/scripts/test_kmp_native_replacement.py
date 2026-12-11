import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory
import time
import unittest
from unittest.mock import patch
import uuid
import xml.etree.ElementTree as ET
import zipfile

from ios_replacement_crashes import BUNDLE, TEST, WARM_TEST, expected
from ios_replacement_mutations import CONTROLS, run_mutations, validate_mutations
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
    labels = ("admission", "prepared", "substitute", "committed")
    task = ":app:ios:iosSimulatorArm64Test"
    flags = ["--rerun-tasks", "--no-build-cache", "--no-configuration-cache", "--console=plain"]

    def setUp(self):
        checkout = Path(__file__).resolve().parents[2]
        self.tree = subprocess.check_output(["git", "rev-parse", "HEAD^{tree}"], cwd=checkout, text=True).strip()
        scratch = TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        self.work = Path(scratch.name) / "checkout"
        self.archive = Path(scratch.name) / "archive"
        harness = Path("documentation/mockups/mutation_harness.py")
        (self.work / harness.parent).mkdir(parents=True)
        shutil.copyfile(checkout / harness, self.work / harness)
        (self.work / "settings.gradle.kts").symlink_to(checkout / "settings.gradle.kts")
        self.sources = {}
        for source in {control[0] for control in CONTROLS.values()}:
            original = subprocess.check_output(["git", "show", f"{self.tree}:{source}"], cwd=checkout)
            (self.work / source.parent).mkdir(parents=True, exist_ok=True)
            (self.work / source).write_bytes(original)
            self.sources[source] = original

    def produce(self, stale=False):
        schedule = [self.labels, *((label,) for label in self.labels), self.labels]
        real_run = subprocess.run
        invocations = []

        def run(args, **kwargs):
            if args[0] != "./gradlew":
                return real_run(args, **kwargs)
            if args[1:] == ["--stop"]:
                return subprocess.CompletedProcess(args, 0, "", "")
            labels = schedule[len(invocations)]
            negative = len(labels) == 1
            filters = [arg for label in labels for arg in ("--tests", "*" + CONTROLS[label][1])]
            self.assertEqual(args, ["./gradlew", self.task, *filters, *self.flags])
            invocations.append(labels)
            sources = self.sources.copy()
            if negative:
                source, _, _, old, new = CONTROLS[labels[0]]
                sources[source] = sources[source].replace(old.encode(), new.encode())
            for source, expected_bytes in sources.items():
                self.assertEqual((self.work / source).read_bytes(), expected_bytes)

            results = self.work / "app/ios/build/test-results/iosSimulatorArm64Test"
            results.mkdir(parents=True, exist_ok=True)
            suites = {}
            status = " FAILED" if negative else ""
            output = f"> Task {self.task}{status}\n"
            for label in labels:
                _, method, assertion, _, _ = CONTROLS[label]
                klass = "IosRuntimeTest" if label == "admission" else "IosReplacementPreflightTest"
                suite = "iosSimulatorArm64Test.io.github.stslex.workeeper.app.ios." + klass
                xml = suites.setdefault(suite, ET.Element("testsuite", name=suite, skipped="0", errors="0"))
                test = ET.SubElement(xml, "testcase", classname=suite, name=method + "[iosSimulatorArm64]")
                if negative:
                    ET.SubElement(test, "failure", message="kotlin.AssertionError: " + assertion)
                    output += method + "[iosSimulatorArm64] FAILED\n"
            for suite, xml in suites.items():
                xml.set("tests", str(len(xml)))
                xml.set("failures", str(int(negative)))
                path = results / f"TEST-{suite}.xml"
                ET.ElementTree(xml).write(path)
                mtime = 1 if stale and suite.endswith(".IosRuntimeTest") else time.time_ns()
                os.utime(path, ns=(mtime, mtime))
            output += "354 actionable tasks: 354 executed\n"
            if "stdout" in kwargs and hasattr(kwargs["stdout"], "write"):
                kwargs["stdout"].write(output)
            return subprocess.CompletedProcess(args, int(negative), output, "")

        # The real harness edits only the source copies under its temporary checkout.
        with chdir(self.work), patch.dict(os.environ, GITHUB_ACTIONS="true"), \
                patch("subprocess.run", side_effect=run):
            run_mutations(self.archive, self.tree)
        self.assertEqual(invocations, schedule)

    def verify(self):
        with chdir(self.archive.parent):
            validate_mutations(self.archive, self.tree)

    def test_six_runs_replay_after_extraction_outside_the_checkout(self):
        self.produce()
        self.assertEqual(
            {p.parent.relative_to(self.archive).as_posix() for p in self.archive.rglob("gradle.log")},
            {"green", "restored", *(label + "/red" for label in self.labels)},
        )
        self.assertEqual([len(list((self.archive / stage).glob("TEST-*.xml"))) for stage in ("green", "restored")],
                         [2, 2])
        extracted = self.archive.with_name("extracted")
        bundle = self.archive.with_suffix(".zip")
        mtimes = {}
        with zipfile.ZipFile(bundle, "w") as archive:
            for path in self.archive.rglob("*"):
                if path.is_file():
                    member = path.relative_to(self.archive)
                    mtimes[member] = path.stat().st_mtime_ns
                    archive.write(path, member)
        with zipfile.ZipFile(bundle) as archive:
            archive.extractall(extracted)
        # The Native archive reader reapplies each member's recorded nanosecond mtime.
        for member, mtime in mtimes.items():
            os.utime(extracted / member, ns=(mtime, mtime))
        self.archive = extracted
        self.verify()
        shutil.copytree(extracted / "green", extracted / "admission/green")
        with self.assertRaisesRegex(ValueError, "control layout"):
            self.verify()

    def test_collector_rejects_stale_xml_for_a_required_class(self):
        with self.assertRaises(ValueError):
            self.produce(stale=True)

    def test_archive_rejects_xml_from_the_start_of_an_earlier_run(self):
        self.produce()
        stage = self.archive / "restored"
        xml = next(stage.glob("TEST-*.xml"))
        times = json.loads((stage / "times.json").read_text())
        times["xml_mtime_ns"][xml.name] = times["started_ns"]
        os.utime(xml, ns=(times["started_ns"], times["started_ns"]))
        write_json(stage / "times.json", times)
        with self.assertRaises(ValueError):
            self.verify()

    def test_batch_requires_each_identity_and_all_successful_testcases(self):
        self.produce()
        for stage in ("green", "restored"):
            xml = next((self.archive / stage).glob("TEST-*IosReplacementPreflightTest.xml"))
            original, mtime = xml.read_bytes(), xml.stat().st_mtime_ns
            for change in ("missing", "duplicate", "failure", "skipped", "error"):
                with self.subTest(stage=stage, change=change):
                    suite = ET.fromstring(original)
                    test = suite.findall("testcase")[-1]
                    if change == "missing":
                        suite.remove(test)
                        suite.set("tests", "2")
                    elif change == "duplicate":
                        test.set("name", suite.find("testcase").get("name"))
                    else:
                        ET.SubElement(test, change)
                        suite.set({"skipped": "skipped", "failure": "failures", "error": "errors"}[change], "1")
                    ET.ElementTree(suite).write(xml)
                    os.utime(xml, ns=(mtime, mtime))
                    with self.assertRaises(ValueError):
                        self.verify()
            xml.write_bytes(original)
            os.utime(xml, ns=(mtime, mtime))

    def test_archive_binds_mutants_and_restorations_to_git(self):
        self.produce()
        for filename, key, wrong in (("substitute/source.json", "mutated", "0" * 64),
                                     ("admission/source.json", "restored", "0" * 64),
                                     ("committed/source.json", "restored_mode", 0o777),
                                     ("restored/sources.json", str(CONTROLS["prepared"][0]), "0" * 64)):
            with self.subTest(filename=filename, key=key):
                path = self.archive / filename
                original = json.loads(path.read_text())
                write_json(path, {**original, key: wrong})
                with self.assertRaises(ValueError):
                    self.verify()
                write_json(path, original)

    def test_red_requires_the_named_assertion_and_harness_verdict(self):
        self.produce()
        red = self.archive / "prepared/red"
        xml = next(red.glob("TEST-*.xml"))
        original, mtime = xml.read_bytes(), xml.stat().st_mtime_ns
        suite = ET.fromstring(original)
        suite.find("testcase/failure").set("message", "unrelated test failure")
        ET.ElementTree(suite).write(xml)
        os.utime(xml, ns=(mtime, mtime))
        with self.assertRaisesRegex(ValueError, "wrong Apple mutation assertion"):
            self.verify()
        xml.write_bytes(original)
        os.utime(xml, ns=(mtime, mtime))
        (red / "harness.log").write_text("=== prepared -> RED (no named test — check)\n")
        with self.assertRaisesRegex(ValueError, "mutation harness"):
            self.verify()

    def test_positive_and_negative_runs_require_forced_gradle_execution(self):
        self.produce()
        for stage in ("green", "substitute/red", "restored"):
            for name in ("gradle.log", "args.json"):
                with self.subTest(stage=stage, name=name):
                    path = self.archive / stage / name
                    original = path.read_text()
                    if name == "gradle.log":
                        path.write_text(original.replace("354 executed", "353 executed, 1 from cache"))
                    else:
                        write_json(path, [arg for arg in json.loads(original) if arg != "--no-build-cache"])
                    with self.assertRaises(ValueError):
                        self.verify()
                    path.write_text(original)

    def test_selected_task_must_finish_with_the_expected_verdict(self):
        self.produce()
        task = f"> Task {self.task}"
        for stage in ("green", "restored"):
            path = self.archive / stage / "gradle.log"
            original = path.read_text()
            for status in ("FAILED", "SKIPPED", "FROM-CACHE", "UP-TO-DATE"):
                for progress in ("", task + "\n"):
                    with self.subTest(stage=stage, status=status, progress=bool(progress)):
                        path.write_text(original.replace(task + "\n", progress + task + " " + status + "\n"))
                        with self.assertRaises(ValueError):
                            self.verify()
            path.write_text(original)

        red = self.archive / "admission/red/gradle.log"
        failed = red.read_text()
        red.write_text(failed.replace(task + " FAILED", task))
        with self.assertRaises(ValueError):
            self.verify()
        red.write_text(failed.replace(task + " FAILED", task + "\n" + task + " FAILED"))
        self.verify()
