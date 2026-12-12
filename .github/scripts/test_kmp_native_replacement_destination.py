import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import ios_replacement_destination as destination


class ReplacementDestinationTest(unittest.TestCase):
    udid = "CAB4E1F4-1C7C-4CD4-ADA6-7A8B6169BBE0"
    placeholder = "{ platform:iOS Simulator, id:dvtdevice-DVTiOSDeviceSimulatorPlaceholder-iphonesimulator:placeholder, name:Any iOS Simulator Device }"
    assigned = f"{{ platform:iOS Simulator, arch:arm64, id:{udid}, OS:26.5, name:Warm }}"

    def probe(self, root, xcode_outputs, booted=True):
        now = 0
        plan = root / "Warm.xctestrun"

        def advance(seconds):
            nonlocal now
            now += seconds

        def execute(args, **kwargs):
            if args[0] == "xcrun":
                self.assertEqual(args, ["xcrun", "simctl", "list", "devices", self.udid, "-j"])
                device = {"udid": self.udid, "state": "Booted" if booted else "Shutdown", "isAvailable": True}
                answer = json.dumps({"devices": {"com.apple.CoreSimulator.SimRuntime.iOS-26-5": [device]}})
            else:
                self.assertEqual(args, ["xcodebuild", "-xctestrun", str(plan), "-destination",
                                        f"platform=iOS Simulator,id={self.udid}", "-showdestinations",
                                        "test-without-building"])
                answer = next(xcode_outputs)
            return subprocess.CompletedProcess(args, 0, stdout=answer)

        with patch.object(destination.subprocess, "run", side_effect=execute), \
                patch.object(destination.time, "monotonic", side_effect=lambda: now), \
                patch.object(destination.time, "sleep", side_effect=advance):
            destination.wait_for_destination(self.udid, plan, root, 4)

    def test_generic_then_eligible_same_plan_and_device(self):
        header = 'Destinations compatible with the "Workeeper" scheme:'
        states = [header + "\n" + self.placeholder, header + "\n" + self.assigned]
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.probe(root, iter(states))
            log = [json.loads(row) for row in (root / "destination.jsonl").read_text().splitlines()]
            self.assertEqual([row["output"] for row in log if row["command"][0] == "xcodebuild"], states)

    def test_absent_or_ineligible_destination_cannot_substitute_for_case(self):
        other = self.assigned.replace(self.udid, "AA84D3EE-E391-4DFB-B568-42D90EBC23D3")
        for header, ineligible in [
                ('Available destinations for the "Workeeper" scheme:', 'Ineligible destinations for the "Workeeper" scheme:'),
                ('Destinations compatible with the "Workeeper" scheme:', 'Destinations incompatible with the "Workeeper" scheme:')]:
            listing = "\n".join([header, self.placeholder, other, ineligible, self.assigned])
            with self.subTest(header=header), TemporaryDirectory() as tmp:
                with self.assertRaisesRegex(RuntimeError, self.udid):
                    self.probe(Path(tmp), iter([listing, listing]))
            self.assertTrue(destination.eligible_destination(header + "\n" + self.assigned, self.udid))

    def test_xcode_listing_cannot_substitute_for_a_booted_case_device(self):
        listing = 'Available destinations for the "Workeeper" scheme:\n' + self.assigned
        with TemporaryDirectory() as tmp, self.assertRaisesRegex(RuntimeError, self.udid):
            self.probe(Path(tmp), iter([listing, listing]), booted=False)

    def test_slow_showdestinations_exceeds_20_seconds_with_expected_timeouts(self):
        now = 0
        timeouts = []
        header = 'Destinations compatible with the "Workeeper" scheme:'
        device = {"udid": self.udid, "state": "Booted", "isAvailable": True}
        inventory = json.dumps({"devices": {"com.apple.CoreSimulator.SimRuntime.iOS-26-5": [device]}})

        def execute(args, **kwargs):
            nonlocal now
            timeouts.append((args[0], kwargs["timeout"]))
            if args[0] == "xcrun":
                now += 1
                return subprocess.CompletedProcess(args, 0, stdout=inventory)
            now += 25
            return subprocess.CompletedProcess(args, 0, stdout=header + "\n" + self.assigned)

        with TemporaryDirectory() as tmp, \
                patch.object(destination.subprocess, "run", side_effect=execute), \
                patch.object(destination.time, "monotonic", side_effect=lambda: now), \
                patch.object(destination.time, "sleep"):
            root = Path(tmp)
            destination.wait_for_destination(self.udid, root / "Warm.xctestrun", root, 360)
        self.assertEqual(timeouts, [("xcrun", 45), ("xcodebuild", 120)])

    def test_per_call_timeouts_clamp_to_remaining_budget(self):
        now = 0
        timeouts = []
        header = 'Destinations compatible with the "Workeeper" scheme:'
        device = {"udid": self.udid, "state": "Booted", "isAvailable": True}
        inventory = json.dumps({"devices": {"com.apple.CoreSimulator.SimRuntime.iOS-26-5": [device]}})

        def execute(args, **kwargs):
            nonlocal now
            timeouts.append((args[0], kwargs["timeout"]))
            if args[0] == "xcrun":
                now += 3
                return subprocess.CompletedProcess(args, 0, stdout=inventory)
            return subprocess.CompletedProcess(args, 0, stdout=header + "\n" + self.assigned)

        with TemporaryDirectory() as tmp, \
                patch.object(destination.subprocess, "run", side_effect=execute), \
                patch.object(destination.time, "monotonic", side_effect=lambda: now), \
                patch.object(destination.time, "sleep"):
            root = Path(tmp)
            destination.wait_for_destination(self.udid, root / "Warm.xctestrun", root, 10)
        self.assertEqual(timeouts, [("xcrun", 10), ("xcodebuild", 7)])

    def test_timeout_expired_logs_null_exit_and_retries_until_eligible(self):
        now = 0
        calls = 0
        header = 'Destinations compatible with the "Workeeper" scheme:'
        device = {"udid": self.udid, "state": "Booted", "isAvailable": True}
        inventory = json.dumps({"devices": {"com.apple.CoreSimulator.SimRuntime.iOS-26-5": [device]}})

        def execute(args, **kwargs):
            nonlocal now, calls
            if args[0] == "xcrun":
                return subprocess.CompletedProcess(args, 0, stdout=inventory)
            calls += 1
            if calls == 1:
                now += 120
                raise subprocess.TimeoutExpired(args, kwargs["timeout"], output=b"partial\n")
            return subprocess.CompletedProcess(args, 0, stdout=header + "\n" + self.assigned)

        with TemporaryDirectory() as tmp, \
                patch.object(destination.subprocess, "run", side_effect=execute), \
                patch.object(destination.time, "monotonic", side_effect=lambda: now), \
                patch.object(destination.time, "sleep"):
            root = Path(tmp)
            destination.wait_for_destination(self.udid, root / "Warm.xctestrun", root, 360)
            rows = [json.loads(line) for line in (root / "destination.jsonl").read_text().splitlines()]
        timed_out = [row for row in rows if row["command"][0] == "xcodebuild"][0]
        self.assertIsNone(timed_out["exit"])
        self.assertEqual(timed_out["output"], "partial\n")


if __name__ == "__main__":
    unittest.main()
