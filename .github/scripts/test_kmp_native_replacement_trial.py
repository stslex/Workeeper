"""Exercise trial's evidence checks without Xcode or a running simulator."""
import hashlib
from itertools import count
import json
from pathlib import Path
import plistlib
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch
from uuid import UUID

import ios_replacement_crashes as runner


def uid(number):
    return str(UUID(int=number))


class TrialFixture:
    def __init__(self, root, point):
        self.root, self.point = root, point
        self.data = root / "data"
        self.raw = self.data / "Library/Caches/PhaseNine"
        self.raw.mkdir(parents=True)
        self.plan = root / "plan.xctestrun"
        self.plan.write_bytes(plistlib.dumps({"ui": {"IsUITestBundle": True}}))
        (root / "Info.plist").write_bytes(plistlib.dumps({
            "CFBundleIdentifier": runner.BUNDLE, "CFBundleExecutable": "Workeeper",
        }))
        self.admissions, self.checkpoints = [], {}
        self.receipts = count(20)
        self.write_launch(0)
        if point == "Warm":
            self.before = self.event(0, "Serving", "B")
            self.write("Serving", dict(self.before, receipt=uid(90)))
            self.write("LeaseTimedOut", self.event(0, "LeaseTimedOut", "2", owner=uid(3)))
            self.write("SuccessorAdmitted", self.event(0, "SuccessorAdmitted", "2/3"))
            self.rows = runner.expected(["B"], "nonce")
        else:
            phase, _, recovered = runner.POINTS[point]
            self.before = self.event(0, point, phase)
            self.write(point, self.before)
            active = uid(2) if recovered == "A" else uid(1)
            self.rows = runner.expected(["P"] if recovered == "A" else ["A", "Late A"], "nonce")
            for index, stage in enumerate(("deployed", "post-acknowledgement", "post-write"), 1):
                self.write_launch(index)
                event = self.event(index, "Admitted", recovered, prior_undo=active)
                self.admissions.append(event)
                path = self.write(event["launch"] + "-Admitted", event)
                self.checkpoints[stage] = {
                    "launch": event["launch"], "pid": event["pid"],
                    "admission_sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                }
            terminal = "RestoreFailed" if recovered == "A" else "RestoreSucceeded"
            delivered = self.event(1, "Delivered", terminal, owner=uid(4) if recovered == "A" else uid(1),
                                   prior_undo=active)
            self.write(delivered["launch"] + "-Delivered", delivered)
            if point != "Delivered":
                self.write(delivered["launch"] + "-Finalized", dict(delivered, barrier="Finalized", receipt=uid(91)))
        self.live = runner.expected(["A", "Late A"] if point == "Prepared" else ["B"], "nonce")
        self.sample = root / "barrier.json"
        self.sample.write_text(json.dumps({"barrier": self.before, "live_rows": self.live}))
        self.deployment = root / "deployment.json"
        self.record = dict(point=point, case_nonce=uid(5), nonce="nonce", source_tree="tree",
                           udid="device", bundle=runner.BUNDLE, relaunches=self.checkpoints)
        self.deployment.write_text(json.dumps(self.record))

    def event(self, index, barrier, phase, owner=uid(1), prior_undo=uid(2)):
        return dict(launch=uid(10 + index), pid=100 + index, barrier=barrier, phase=phase,
                    receipt=uid(next(self.receipts)), owner=owner, prior_undo=prior_undo,
                    source_tree="tree", nonce="nonce", case_nonce=uid(5), udid="device", bundle=runner.BUNDLE)

    def write(self, name, event):
        path = self.raw / (name + ".json")
        path.write_text(json.dumps(event))
        return path

    def write_launch(self, index):
        event = self.event(index, "Launch", "Normal" if index else "Fixture", owner="", prior_undo="")
        self.write(event["launch"] + "-Launch", event)

    def run(self):
        device = {"deviceId": "device", "architecture": "arm64", "platform": "iOS Simulator"}
        identity = runner.WARM_TEST if self.point == "Warm" else runner.TEST
        summary = dict(devicesAndConfigurations=[{"device": device}], totalTestCount=1, passedTests=1,
                       failedTests=0, skippedTests=0, expectedFailures=0, result="Passed")
        nodes = {"devices": [device], "testNodes": [{
            "nodeType": "Test Case", "result": "Passed",
            "nodeIdentifierURL": "test://com.apple.xcode/Workeeper/" + identity,
        }]}
        measured = self.data, self.before, self.live, self.admissions
        with patch.object(runner.uuid, "uuid4", return_value=UUID(int=5)), \
                patch.object(runner, "wait_for_destination"), \
                patch.object(runner.subprocess, "Popen", return_value=Mock(**{"poll.return_value": 0})), \
                patch.object(runner, "coordinate", return_value=measured), \
                patch.object(runner, "row_sets", return_value=self.rows):
            return runner.trial("device", self.root, self.plan, self.root, "nonce", "tree", self.point,
                                Mock(return_value=(summary, nodes)))


class TrialEvidenceTest(unittest.TestCase):
    def fixture(self, point):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        return TrialFixture(Path(temporary.name), point)

    def test_all_scenarios_accept_sql_tuples_and_warm_receipt_rotation(self):
        for point in ("Warm", "Prepared", "Renamed", "Committed", "Delivered"):
            with self.subTest(point=point):
                fixture = self.fixture(point)
                case = fixture.run()
                if point == "Warm":
                    self.assertEqual(case["barrier"], dict(fixture.before, receipt=uid(90)))
                else:
                    self.assertEqual(case["barrier"], fixture.before)
                    self.assertEqual(case["post_write"], fixture.admissions[-1])

    def test_warm_rejects_wrong_serving_phase_even_when_both_samples_agree(self):
        fixture = self.fixture("Warm")
        fixture.before["phase"] = "A"
        fixture.write("Serving", fixture.before)
        fixture.sample.write_text(json.dumps({"barrier": fixture.before, "live_rows": fixture.live}))
        with self.assertRaisesRegex(ValueError, "wrong warm serving barrier"):
            fixture.run()

    def test_warm_rejects_changed_launch_with_unchanged_pid(self):
        fixture = self.fixture("Warm")
        fixture.write("Serving", dict(fixture.before, launch=uid(99)))
        with self.assertRaisesRegex(ValueError, "barrier receipt differs"):
            fixture.run()

    def test_warm_rotation_requires_a_valid_final_receipt(self):
        for receipt in (None, "invalid"):
            with self.subTest(receipt=receipt):
                fixture = self.fixture("Warm")
                serving = fixture.before.copy()
                if receipt is None:
                    del serving["receipt"]
                else:
                    serving["receipt"] = receipt
                fixture.write("Serving", serving)
                with self.assertRaises(ValueError):
                    fixture.run()
        fixture = self.fixture("Warm")
        fixture.write("Serving", fixture.before)
        self.assertEqual(fixture.run()["barrier"], fixture.before)

    def test_warm_admission_must_belong_to_the_serving_launch(self):
        fixture = self.fixture("Warm")
        path = fixture.raw / "SuccessorAdmitted.json"
        fixture.write("SuccessorAdmitted", dict(json.loads(path.read_text()), launch=uid(99)))
        with self.assertRaisesRegex(ValueError, "warm swap lacks admission evidence"):
            fixture.run()

    def test_prepared_requires_the_original_fixture_barrier(self):
        fixture = self.fixture("Prepared")
        fixture.write("Prepared", dict(fixture.before, receipt=uid(99)))
        with self.assertRaisesRegex(ValueError, "barrier differs from raw fixture receipt"):
            fixture.run()

    def test_each_barrier_requires_independently_recorded_rows(self):
        for point in ("Warm", *runner.POINTS):
            with self.subTest(point=point):
                fixture = self.fixture(point)
                fixture.sample.write_text(json.dumps({"barrier": fixture.before, "live_rows": []}))
                with self.assertRaisesRegex(ValueError, "barrier SQL rows differ"):
                    fixture.run()

    def test_each_checkpoint_requires_the_original_admission_bytes(self):
        for point in runner.POINTS:
            for index, stage in enumerate(("deployed", "post-acknowledgement", "post-write")):
                with self.subTest(point=point, stage=stage):
                    fixture = self.fixture(point)
                    path = fixture.raw / (fixture.admissions[index]["launch"] + "-Admitted.json")
                    path.write_bytes(path.read_bytes() + b"\n")
                    with self.assertRaisesRegex(ValueError, f"raw admission differs at {stage}"):
                        fixture.run()

    def test_prepared_rejects_mismatched_deployment_pid(self):
        fixture = self.fixture("Prepared")
        fixture.checkpoints["deployed"]["pid"] += 1
        fixture.deployment.write_text(json.dumps(fixture.record))
        with self.assertRaisesRegex(ValueError, "recovery launch differs at deployed"):
            fixture.run()

    def test_prepared_admission_requires_a_matching_launch(self):
        for field, value in (("pid", 999), ("launch", uid(99))):
            with self.subTest(field=field):
                fixture = self.fixture("Prepared")
                path = fixture.raw / (fixture.admissions[0]["launch"] + "-Launch.json")
                path.write_text(json.dumps({**json.loads(path.read_text()), field: value}))
                with self.assertRaisesRegex(ValueError, "admission differs from launch"):
                    fixture.run()

    def test_prepared_rejects_checkpoints_from_another_case(self):
        for field in ("point", "nonce", "case_nonce", "source_tree", "bundle", "udid"):
            with self.subTest(field=field):
                fixture = self.fixture("Prepared")
                fixture.deployment.write_text(json.dumps({**fixture.record, field: "another"}))
                with self.assertRaisesRegex(ValueError, "wrong measured deployment"):
                    fixture.run()

    def test_missing_evidence_cannot_be_rebuilt_from_the_case(self):
        for point, name, reason in (
            ("Warm", "barrier.json", "missing barrier sample"),
            ("Prepared", "barrier.json", "missing barrier sample"),
            ("Prepared", "deployment.json", "missing measured deployment"),
        ):
            with self.subTest(point=point, name=name):
                fixture = self.fixture(point)
                (fixture.root / name).unlink()
                with self.assertRaisesRegex(ValueError, reason):
                    fixture.run()
        fixture = self.fixture("Prepared")
        del fixture.checkpoints["post-write"]
        fixture.deployment.write_text(json.dumps(fixture.record))
        with self.assertRaisesRegex(ValueError, "missing ordered relaunch checkpoints"):
            fixture.run()


if __name__ == "__main__":
    unittest.main()
