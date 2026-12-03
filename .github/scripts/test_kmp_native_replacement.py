import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
import uuid

from ios_replacement_mutations import CONTROLS, validate_mutations
from ios_replacement_results import POINTS, validate_crash_cases
from kmp_native_evidence import chdir


def unique():
    return str(uuid.uuid4())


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

    def test_all_three_real_barriers_required(self):
        self.verify()
        del self.cases["Renamed"]
        with self.assertRaisesRegex(ValueError, "missing durable crash case"):
            self.verify()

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
