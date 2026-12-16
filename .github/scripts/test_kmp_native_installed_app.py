from contextlib import contextmanager, nullcontext
import copy
import json
import os
from pathlib import Path
import signal
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from ios_app_results import HOST, PERSISTENCE, REQUIRED, validate, validate_embed
import run_ios_app


class InstalledAppEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.udid = "8ba0d52c-d4da-4d5e-9ddd-48a2edd61574"
        self.device = {"deviceId": self.udid, "architecture": "arm64", "platform": "iOS Simulator"}
        self.summary = {
            "devicesAndConfigurations": [{"device": self.device}],
            "result": "Passed",
            "totalTestCount": len(REQUIRED),
            "passedTests": len(REQUIRED),
            "failedTests": 0,
            "expectedFailures": 0,
            "skippedTests": 0,
        }
        self.nodes = {
            "devices": [self.device],
            "testNodes": [
                {
                    "nodeType": "Test Case",
                    "result": "Passed",
                    "nodeIdentifierURL": "test://com.apple.xcode/Workeeper/" + identity,
                }
                for identity in sorted(REQUIRED)
            ],
        }

    def test_both_named_identities_must_pass_on_the_owned_device(self):
        self.assertEqual(set(validate(self.summary, self.nodes, self.udid)), REQUIRED)
        with self.assertRaises(ValueError):
            validate(self.summary, self.nodes, "another-simulator")
        for key, change in (("skippedTests", 1), ("expectedFailures", 1), ("totalTestCount", 0)):
            with self.assertRaises(ValueError):
                validate(dict(self.summary, **{key: change}), self.nodes, self.udid)
        for identity in (HOST, PERSISTENCE):
            altered = copy.deepcopy(self.nodes)
            case = next(n for n in altered["testNodes"] if n["nodeIdentifierURL"].endswith(identity))
            case["nodeIdentifierURL"] += "Renamed"
            with self.assertRaises(ValueError):
                validate(self.summary, altered, self.udid)

    def test_static_embed_requires_ci_flags_tasks_and_build_successful(self):
        log = (
            "Workeeper Gradle :app:ios:embedAndSignAppleFrameworkForXcode -PciVerification=true --build-cache --console=plain\n"
            "> Task :app:ios:linkDebugFrameworkIosSimulatorArm64 FROM-CACHE\n"
            "> Task :app:ios:assembleDebugAppleFrameworkForXcodeIosSimulatorArm64\n"
            "> Task :app:ios:syncComposeResourcesForIos UP-TO-DATE\n"
            "> Task :app:ios:embedAndSignAppleFrameworkForXcode SKIPPED\n"
            "BUILD SUCCESSFUL in 4s\n"
            "300 actionable tasks: 10 executed, 290 from cache\n"
        )
        self.assertEqual(validate_embed(log), "300 actionable tasks: 10 executed, 290 from cache")
        for altered in (
            log.replace("--build-cache", ""),
            log.replace("> Task :app:ios:syncComposeResourcesForIos UP-TO-DATE\n", ""),
            log.replace("BUILD SUCCESSFUL in 4s\n", ""),
        ):
            with self.assertRaises(ValueError):
                validate_embed(altered)

    def test_is_kotlin_daemon_command_filters_java_kotlin_daemons_only(self):
        cls = run_ios_app.KOTLIN_DAEMON_CLASS
        for matching in (
            f"/usr/bin/java -Xmx2g {cls}",
            f"java -cp /a/b {cls} -autoshutdownIdleSeconds=7200",
            f"/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java -Xmx2g {cls}",
        ):
            with self.subTest(matching=matching):
                self.assertTrue(run_ios_app.is_kotlin_daemon_command(matching))
        for rejected in (
            "/usr/bin/java -Xmx3584m org.gradle.launcher.daemon.bootstrap.GradleDaemon 9.3.1",
            "/usr/bin/java -Xmx1g worker.org.gradle.process.internal.worker.GradleWorkerMain",
            f"grep {cls}",
            f"bash /tmp/helper /usr/bin/java {cls}",
            f"python3 -c print {cls}",
        ):
            with self.subTest(rejected=rejected):
                self.assertFalse(run_ios_app.is_kotlin_daemon_command(rejected))

    def test_kotlin_daemon_pids_filters_uid_self_zombies_and_unrelated_processes(self):
        uid = 501
        self_pid = 999
        cls = run_ios_app.KOTLIN_DAEMON_CLASS
        gradle_cls = run_ios_app.GRADLE_DAEMON_CLASS
        ps_output = "\n".join([
            f"  202 {uid} S    /usr/bin/java -Xmx2g {cls}",
            f"  101 {uid} S    /Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java -Xmx2g {cls}",
            f"  303 {uid + 1} S  /usr/bin/java -Xmx2g {cls}",
            f"  404 {uid} Z+   /usr/bin/java -Xmx2g {cls}",
            f"  {self_pid} {uid} S /usr/bin/java -Xmx2g {cls}",
            f"  505 {uid} S    /usr/bin/java -Xmx3584m {gradle_cls}",
            f"  506 {uid + 1} S /usr/bin/java -Xmx3584m {gradle_cls}",
            f"  507 {uid} Z    /usr/bin/java -Xmx3584m {gradle_cls}",
            f"  606 {uid} S    grep {cls}",
        ])
        with patch.object(run_ios_app.os, "getuid", return_value=uid), \
                patch.object(run_ios_app.os, "getpid", return_value=self_pid), \
                patch.object(
                    run_ios_app.subprocess,
                    "run",
                    return_value=subprocess.CompletedProcess(["ps"], 0, stdout=ps_output, stderr=""),
                ):
            self.assertEqual(run_ios_app.kotlin_daemon_pids(), [101, 202])
            self.assertEqual(run_ios_app.gradle_daemon_pids(), [505])

    def test_stop_build_daemons_runs_gradle_stop_and_terminates_cleanly_without_sigkill(self):
        kills = []
        pid_polls = iter([[101, 202], []])
        with patch.object(
            run_ios_app.subprocess,
            "run",
            return_value=subprocess.CompletedProcess(["./gradlew", "--stop"], 0, stdout=""),
        ) as gradle_stop, \
                patch.object(run_ios_app, "kotlin_daemon_pids", side_effect=lambda: next(pid_polls)), \
                patch.object(run_ios_app, "gradle_daemon_pids", return_value=[]), \
                patch.object(run_ios_app.os, "kill", side_effect=lambda pid, sig: kills.append((pid, sig))), \
                patch.object(run_ios_app.time, "sleep"):
            run_ios_app.stop_build_daemons()
        gradle_stop.assert_called_once_with(
            ["./gradlew", "--stop"],
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            timeout=30,
        )
        self.assertEqual(kills, [(101, signal.SIGTERM), (202, signal.SIGTERM)])

    def test_stop_build_daemons_waits_for_gradle_daemon_drain_without_signaling_it(self):
        gradle_polls = iter([[777], [777], []])
        sleeps = []
        with patch.object(
            run_ios_app.subprocess,
            "run",
            return_value=subprocess.CompletedProcess(["./gradlew", "--stop"], 0, stdout="1 Daemon stopped\n"),
        ), \
                patch.object(run_ios_app, "kotlin_daemon_pids", return_value=[]), \
                patch.object(run_ios_app, "gradle_daemon_pids", side_effect=lambda: next(gradle_polls)), \
                patch.object(run_ios_app.os, "kill") as kill, \
                patch.object(run_ios_app.time, "sleep", side_effect=lambda s: sleeps.append(s)):
            run_ios_app.stop_build_daemons()
        kill.assert_not_called()
        self.assertEqual(len(sleeps), 2)

    def test_stop_build_daemons_noop_when_no_kotlin_daemons_and_tolerates_gradle_timeout(self):
        with patch.object(
            run_ios_app.subprocess,
            "run",
            side_effect=subprocess.TimeoutExpired(["./gradlew", "--stop"], 30),
        ), \
                patch.object(run_ios_app, "kotlin_daemon_pids", return_value=[]), \
                patch.object(run_ios_app, "gradle_daemon_pids", return_value=[]), \
                patch.object(run_ios_app.os, "kill") as kill:
            run_ios_app.stop_build_daemons()
        kill.assert_not_called()

    def test_stop_build_daemons_escalates_to_sigkill_only_after_15s_timeout(self):
        now = 0.0
        kills = []
        sigkill_sent = False

        def advance(seconds):
            nonlocal now
            now += seconds

        def fake_kill(pid, sig):
            nonlocal sigkill_sent
            kills.append((pid, sig))
            if sig == signal.SIGKILL:
                sigkill_sent = True

        with patch.object(
            run_ios_app.subprocess,
            "run",
            return_value=subprocess.CompletedProcess(["./gradlew", "--stop"], 0, stdout=""),
        ), \
                patch.object(run_ios_app, "kotlin_daemon_pids", side_effect=lambda: [] if sigkill_sent else [303]), \
                patch.object(run_ios_app, "gradle_daemon_pids", return_value=[]), \
                patch.object(run_ios_app.os, "kill", side_effect=fake_kill), \
                patch.object(run_ios_app.time, "monotonic", side_effect=lambda: now), \
                patch.object(run_ios_app.time, "sleep", side_effect=advance):
            run_ios_app.stop_build_daemons()
        self.assertEqual(kills, [(303, signal.SIGTERM), (303, signal.SIGKILL)])

    def test_device_context_defers_boot_when_requested_and_always_cleans_up(self):
        env = {"GITHUB_RUN_ID": "123", "GITHUB_RUN_ATTEMPT": "2"}
        for boot in (False, True):
            commands = []
            cleanup = []

            def fake_command(*args):
                commands.append(args)
                return "UDID-1" if args[:3] == ("xcrun", "simctl", "create") else ""

            with self.subTest(boot=boot), patch.dict(os.environ, env), \
                    patch.object(run_ios_app, "command", side_effect=fake_command), \
                    patch.object(run_ios_app.subprocess, "run", side_effect=lambda args, **kw: cleanup.append(tuple(args))):
                with self.assertRaisesRegex(RuntimeError, "boom"):
                    with run_ios_app.device("positive", "runtime", boot=boot) as udid:
                        self.assertEqual(udid, "UDID-1")
                        raise RuntimeError("boom")
            expected_commands = [
                (
                    "xcrun",
                    "simctl",
                    "create",
                    "Workeeper-app-123-2-positive",
                    "com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro",
                    "runtime",
                )
            ]
            if boot:
                expected_commands.extend([
                    ("xcrun", "simctl", "boot", "UDID-1"),
                    ("xcrun", "simctl", "bootstatus", "UDID-1", "-b"),
                ])
            expected_commands.append(("xcrun", "simctl", "delete", "UDID-1"))
            self.assertEqual(commands, expected_commands)
            self.assertEqual(cleanup, [("xcrun", "simctl", "shutdown", "UDID-1")])

    def test_exercise_builds_shutdown_stops_daemons_then_boots_and_tests(self):
        events = []
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            app_dir = root / "installed"
            app_dir.mkdir()
            build_root = root / "derived"
            build_root.mkdir()
            fixture = root / "workeeper-picker.png"
            fixture.write_bytes(b"png")

            @contextmanager
            def fake_device(name, runtime, *, boot=True):
                events.append(("device", name, boot))
                yield f"udid-{name}"

            def fake_run(args, log, expected=0):
                action = args[-1]
                events.append(("run", action, expected))
                log.write_text("ok")
                return expected

            def fake_command(*args):
                events.append(("command", args[:3]))
                if args[:3] == ("xcrun", "simctl", "list"):
                    return json.dumps({"devices": {}, "runtimes": []})
                return ""

            with patch.object(run_ios_app, "APP", app_dir), \
                    patch.object(run_ios_app, "PHOTO_FIXTURE", fixture), \
                    patch.object(run_ios_app, "device", side_effect=fake_device), \
                    patch.object(run_ios_app, "run", side_effect=fake_run), \
                    patch.object(
                        run_ios_app,
                        "stop_build_daemons",
                        side_effect=lambda: events.append(("stop_build_daemons",)),
                    ), \
                    patch.object(
                        run_ios_app,
                        "validate_embed",
                        side_effect=lambda log: events.append(("validate_embed",)) or "10 executed",
                    ), \
                    patch.object(
                        run_ios_app,
                        "boot_device",
                        side_effect=lambda udid: events.append(("boot_device", udid)),
                    ), \
                    patch.object(
                        run_ios_app,
                        "owned_simulator_runtime",
                        side_effect=lambda udid, inv: events.append(("owned_simulator_runtime", udid)) or {"simulator": udid},
                    ), \
                    patch.object(run_ios_app, "command", side_effect=fake_command), \
                    patch.object(run_ios_app, "views", side_effect=lambda b, d: events.append(("views",)) or ({}, {})), \
                    patch.object(run_ios_app, "validate", side_effect=lambda *a: events.append(("validate",)) or {}), \
                    patch.object(run_ios_app, "recovery", side_effect=lambda *a: events.append(("recovery",))), \
                    patch.object(run_ios_app.shutil, "rmtree"):
                run_ios_app.exercise("runtime", build_root)

        self.assertEqual(events, [
            ("device", "positive", False),
            ("run", "build-for-testing", 0),
            ("stop_build_daemons",),
            ("validate_embed",),
            ("boot_device", "udid-positive"),
            ("command", ("xcrun", "simctl", "list")),
            ("owned_simulator_runtime", "udid-positive"),
            ("command", ("xcrun", "simctl", "addmedia")),
            ("run", "test-without-building", 0),
            ("views",),
            ("validate",),
            ("recovery",),
        ])

    def test_main_runs_exercise_and_replacements_without_mutations(self):
        events = []
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            app_dir = root / "installed"

            def fake_command(*args):
                if args[:4] == ("xcrun", "simctl", "list", "runtimes"):
                    return json.dumps({
                        "runtimes": [
                            {
                                "isAvailable": True,
                                "identifier": "com.apple.CoreSimulator.SimRuntime.iOS-26-5",
                                "version": "26.5",
                            }
                        ]
                    })
                if args[:3] == ("git", "rev-parse", "HEAD^{tree}"):
                    return "a" * 40
                return ""

            def fake_run(args, log):
                events.append(("run", args[0], log.name))
                log.write_text("ok")
                return 0

            with patch.dict(os.environ, {"RUNNER_TEMP": str(root)}), \
                    patch.object(run_ios_app, "ROOT", root), \
                    patch.object(run_ios_app, "APP", app_dir), \
                    patch.object(run_ios_app, "command", side_effect=fake_command), \
                    patch.object(run_ios_app, "run", side_effect=fake_run), \
                    patch.object(run_ios_app, "exercise", side_effect=lambda *a: events.append(("exercise",))), \
                    patch.object(
                        run_ios_app,
                        "exercise_replacements",
                        side_effect=lambda *a: events.append(("exercise_replacements",)),
                    ):
                run_ios_app.main()

        self.assertEqual(events, [
            ("run", "xcodebuild", "project.log"),
            ("exercise",),
            ("exercise_replacements",),
        ])


if __name__ == "__main__":
    unittest.main()
