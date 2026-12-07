import json
import plistlib
from pathlib import Path
import signal
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

import ios_replacement_crashes as runner


class ReplacementStartupTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.device = "owned-device"
        self.token = "case-token"
        self.data = self.root / self.device / "runner-data"
        self.handshake = self.data / "Library/Caches" / ("PhaseNine-" + self.token)
        self.handshake.mkdir(parents=True)
        self.elapsed = 0
        self.markers = {}
        self.proc = Mock(returncode=None)
        self.proc.poll.side_effect = lambda: self.proc.returncode

    def advance(self, seconds):
        self.elapsed += seconds
        for stage, ready_at in list(self.markers.items()):
            if self.elapsed >= ready_at:
                (self.handshake / (stage + ".ready")).write_text(self.token)
                del self.markers[stage]

    def coordinate(self):
        clock = Mock()
        clock.monotonic.side_effect = lambda: self.elapsed
        clock.sleep.side_effect = self.advance
        lookup = subprocess.CompletedProcess([], 0, stdout=str(self.data))
        with patch.object(runner, "time", clock), patch.object(runner.subprocess, "run", return_value=lookup), \
                patch.object(runner, "deployment", side_effect=LookupError("measuring installed baseline")):
            runner.coordinate(self.proc, self.root, self.device, "run-nonce", self.token, "source", "Warm", self.root)

    def test_delayed_runner_gets_a_separate_fixture_window(self):
        self.markers = {"runner-started": 300, "deployed": 460}
        with self.assertRaisesRegex(LookupError, "measuring installed baseline"):
            self.coordinate()
        self.assertAlmostEqual(self.elapsed, 460, delta=0.3)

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
        with patch.object(runner.subprocess, "Popen", return_value=self.proc), \
                patch.object(runner, "coordinate", side_effect=RuntimeError("fixture deployment readiness")), \
                self.assertRaisesRegex(RuntimeError, "^fixture deployment readiness$"):
            runner.trial(self.device, self.root, plan, self.root, "nonce", "tree", "Warm", Mock())
        self.assertEqual([call.args[0] for call in self.proc.send_signal.call_args_list],
                         [signal.SIGINT, signal.SIGKILL])
        self.assertIn("timed out", (self.root / "test.log").read_text())
        self.assertEqual(json.loads((self.root / "xcode-exit.json").read_text()), -signal.SIGKILL)


if __name__ == "__main__":
    unittest.main()
