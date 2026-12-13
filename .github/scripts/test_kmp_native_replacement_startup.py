from contextlib import contextmanager, nullcontext, redirect_stdout
from io import StringIO
import json
import plistlib
from pathlib import Path
import signal
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

import ios_replacement_crashes as runner
import run_ios_app


class ReplacementStartupTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.device = "owned-device"
        self.token = "case-token"
        self.data = self.root / self.device / "C224D510-A392-4A27-9F23-630933B4E8C9"
        self.handshake = self.data / "Library/Caches" / ("PhaseNine-" + self.token)
        self.handshake.mkdir(parents=True)
        self.elapsed = 0
        self.markers = {}
        self.output = StringIO()
        self.proc = Mock(returncode=None)
        self.proc.poll.side_effect = lambda: self.proc.returncode

    def advance(self, seconds):
        self.elapsed += seconds
        for stage, ready_at in list(self.markers.items()):
            if self.elapsed >= ready_at:
                (self.handshake / (stage + ".ready")).write_text(self.token)
                del self.markers[stage]

    def coordinate(self, runner_data=None):
        clock = Mock()
        clock.monotonic.side_effect = lambda: self.elapsed
        clock.sleep.side_effect = self.advance

        def lookup(args, **kwargs):
            self.assertEqual(args, ["xcrun", "simctl", "get_app_container", self.device, runner.RUNNER, "data"])
            data = self.data if runner_data is None else runner_data()
            return subprocess.CompletedProcess(args, 0, stdout=str(data))

        with redirect_stdout(self.output), patch.object(runner, "time", clock), \
                patch.object(runner.subprocess, "run", side_effect=lookup), \
                patch.object(runner, "deployment", side_effect=LookupError("measuring installed baseline")):
            runner.coordinate(self.proc, self.root, self.device, "run-nonce", self.token, "source", "Warm", self.root, 0)

    def container_messages(self):
        return [line for line in self.output.getvalue().splitlines() if "XCTRunner data container" in line]

    def test_placeholder_rotates_to_final_runner_then_pins_at_startup_marker(self):
        placeholder = self.data.with_name("25019CEE-A2E0-45F2-A1DF-8B8F286E6B60")
        placeholder.mkdir()
        self.markers = {"runner-started": 2, "deployed": 5}
        observed = []

        def runner_data():
            # The full install has its ready marker when simctl first reports the new UUID.
            self.assertNotIn(self.data, observed, "The runner container was looked up again after its marker")
            directory = placeholder if self.elapsed < 2 else self.data
            observed.append(directory)
            return directory

        with self.assertRaises((LookupError, RuntimeError)) as result:
            self.coordinate(runner_data)
        self.assertEqual(str(result.exception), "measuring installed baseline",
                         "Warm did not reach deployment after the runner container changed")
        self.assertEqual(observed[0], placeholder)
        self.assertEqual(observed[-1], self.data)
        self.assertAlmostEqual(self.elapsed, 5, delta=0.3)
        self.assertEqual(self.container_messages(), [
            f"Warm observed XCTRunner data container {placeholder.name} on {self.device}",
            f"Warm observed XCTRunner data container {self.data.name} on {self.device}",
            f"Warm accepted XCTRunner data container {self.data.name} on {self.device}",
        ])

    def test_delayed_runner_gets_a_separate_fixture_window(self):
        self.markers = {"runner-started": 300, "deployed": 460}
        with self.assertRaisesRegex(LookupError, "measuring installed baseline"):
            self.coordinate()
        self.assertAlmostEqual(self.elapsed, 460, delta=0.3)
        self.assertEqual(self.container_messages(), [
            f"Warm observed XCTRunner data container {self.data.name} on {self.device}",
            f"Warm accepted XCTRunner data container {self.data.name} on {self.device}",
        ])

    def test_missing_deployment_marker_expires_after_runner_start(self):
        self.markers = {"runner-started": 175}
        with self.assertRaisesRegex(RuntimeError, "^fixture deployment readiness$"):
            self.coordinate()
        self.assertAlmostEqual(self.elapsed, 175 + 180, delta=0.5)

    def test_deployment_marker_alone_cannot_bypass_runner_start(self):
        self.markers = {"deployed": 2}
        with self.assertRaisesRegex(RuntimeError, "^XCTest runner startup$"):
            self.coordinate()
        self.assertAlmostEqual(self.elapsed, 360, delta=0.3)

    def test_runner_startup_respects_remaining_budget_from_started(self):
        self.elapsed = 355
        with self.assertRaisesRegex(RuntimeError, "^XCTest runner startup$"):
            self.coordinate()
        self.assertAlmostEqual(self.elapsed, 360, delta=0.3)

    def test_trial_decouples_destination_wait_budget_from_runner_startup_budget(self):
        plan = self.root / "plan.xctestrun"
        plan.write_bytes(plistlib.dumps({"ui": {"IsUITestBundle": True}}))
        (self.root / "Info.plist").write_bytes(plistlib.dumps(
            {"CFBundleIdentifier": runner.BUNDLE, "CFBundleExecutable": "Workeeper"}))
        now = 100.0
        observed = {}

        def fake_wait(udid, specific, directory, deadline):
            nonlocal now
            observed["wait_deadline"] = deadline
            now += 210.0

        def fake_popen(args, **kwargs):
            observed["popen_time"] = now
            return self.proc

        def fake_coordinate(proc, folder, udid, nonce, token, source, point, built_executable, started):
            observed["coordinate_started"] = started
            raise RuntimeError("stop-after-coordinate")

        clock = Mock()
        clock.monotonic.side_effect = lambda: now
        with patch.object(runner, "time", clock), \
                patch.object(runner, "wait_for_destination", side_effect=fake_wait), \
                patch.object(runner.subprocess, "Popen", side_effect=fake_popen), \
                patch.object(runner, "coordinate", side_effect=fake_coordinate), \
                self.assertRaisesRegex(RuntimeError, "^stop-after-coordinate$"):
            runner.trial(self.device, self.root, plan, self.root, "nonce", "tree", "Warm", Mock())
        self.assertEqual(observed["wait_deadline"], 100.0 + runner.STARTUP_SECONDS)
        self.assertEqual(observed["popen_time"], 310.0)
        self.assertEqual(observed["coordinate_started"], 310.0)

    def test_fixture_build_selects_the_assigned_ios_simulator(self):
        device = Mock(return_value=nullcontext(self.device))
        with patch.object(run_ios_app, "run", side_effect=InterruptedError("fixture build")) as build, \
                self.assertRaisesRegex(InterruptedError, "fixture build"):
            run_ios_app.exercise_replacements("runtime", self.root, self.root / "evidence", "tree", device)
        device.assert_called_once_with("replacement-build", "runtime", boot=False)
        args = build.call_args.args[0]
        self.assertEqual(args[0], "xcodebuild")
        self.assertEqual(args[-1], "build-for-testing")
        self.assertEqual(args[args.index("-destination") + 1], f"platform=iOS Simulator,id={self.device}")

    def test_exercise_replacements_builds_shutdown_stops_daemons_then_boots_case_simulators(self):
        import ios_replacement_crashes as crashes

        events = []
        evidence = self.root / "evidence"
        points = ("Warm", "Prepared", "Renamed", "Committed", "Delivered")

        @contextmanager
        def fake_device(label, runtime, *, boot=True):
            events.append(("enter", label, boot))
            try:
                yield f"udid-{label}"
            finally:
                events.append(("exit", label))

        def fake_run(args, log):
            events.append(("run", args[0], args[-1]))
            log.write_text("build ok")
            products = self.root / "replacement/Build/Products"
            products.mkdir(parents=True, exist_ok=True)
            (products / "Workeeper.xctestrun").write_bytes(b"plan")

        def fake_stop():
            events.append(("stop_build_daemons",))

        def fake_trial(udid, app, plan, folder, nonce, tree, point, views):
            events.append(("trial", point, udid))
            if point == "Warm":
                return {"barrier": {}, "timeout": {}, "successor": {}, "live_rows": []}
            return {"point": point}

        with patch.object(run_ios_app, "run", side_effect=fake_run), \
                patch.object(run_ios_app, "stop_build_daemons", side_effect=fake_stop), \
                patch.object(run_ios_app, "validate_embed", return_value="100 actionable tasks: 100 executed"), \
                patch.object(run_ios_app, "validate_crash_cases"), \
                patch.object(run_ios_app, "trial", side_effect=fake_trial):
            run_ios_app.exercise_replacements("runtime", self.root, evidence, "tree", fake_device)

        expected = [
            ("enter", "replacement-build", False),
            ("run", "xcodebuild", "build-for-testing"),
            ("exit", "replacement-build"),
            ("stop_build_daemons",),
        ]
        for point in points:
            expected.extend([
                ("enter", f"replacement-{point}", True),
                ("trial", point, f"udid-replacement-{point}"),
                ("exit", f"replacement-{point}"),
            ])
        self.assertEqual(events, expected)

    def test_startup_marker_with_wrong_token_is_rejected(self):
        (self.handshake / "runner-started.ready").write_text(self.token + "\n")
        with self.assertRaisesRegex(ValueError, "^wrong test runner checkpoint$"):
            self.coordinate()
        self.assertNotIn("accepted XCTRunner data container", self.output.getvalue())

    def test_xcode_interrupt_timeout_retains_primary_failure(self):
        plan = self.root / "plan.xctestrun"
        plan.write_bytes(plistlib.dumps({"ui": {"IsUITestBundle": True}}))
        (self.root / "Info.plist").write_bytes(plistlib.dumps(
            {"CFBundleIdentifier": runner.BUNDLE, "CFBundleExecutable": "Workeeper"}))

        def finish(timeout):
            if timeout == 60:
                raise subprocess.TimeoutExpired("xcodebuild", timeout)
            self.proc.returncode = -signal.SIGKILL
            return self.proc.returncode

        self.proc.wait.side_effect = finish
        with patch.object(runner, "wait_for_destination"), \
                patch.object(runner.subprocess, "Popen", return_value=self.proc) as xcodebuild, \
                patch.object(runner, "coordinate", side_effect=RuntimeError("fixture deployment readiness")), \
                self.assertRaisesRegex(RuntimeError, "^fixture deployment readiness$"):
            runner.trial(self.device, self.root, plan, self.root, "nonce", "tree", "Warm", Mock())
        args = xcodebuild.call_args.args[0]
        self.assertEqual(args[0], "xcodebuild")
        self.assertEqual(args[-1], "test-without-building")
        self.assertEqual(args[args.index("-destination") + 1], f"platform=iOS Simulator,id={self.device}")
        self.assertEqual([call.args[0] for call in self.proc.send_signal.call_args_list],
                         [signal.SIGINT, signal.SIGKILL])
        self.assertIn("timed out", (self.root / "test.log").read_text())
        self.assertEqual(json.loads((self.root / "xcode-exit.json").read_text()), -signal.SIGKILL)


if __name__ == "__main__":
    unittest.main()
