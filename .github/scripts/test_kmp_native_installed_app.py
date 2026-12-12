from contextlib import contextmanager, nullcontext
import copy
import hashlib
import json
import os
from pathlib import Path
import signal
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from ios_app_results import HOST, PERSISTENCE, REQUIRED, empty_xcresult_payloads, replay_bundle, validate, validate_embed
from kmp_native_evidence import inventory
import run_ios_app


class InstalledAppEvidenceTest(unittest.TestCase):
    def test_empty_xcode_payload_is_hashed_but_empty_reports_and_other_objects_are_rejected(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            name = "data.0~eGoC90IBWQPGxv2FJVLScpEvR0DhWEdhiobiF_cfVBnSXhAxr-5YUxOJZESTTrBLkDpoWxRIt1XVb3Aa_pvizg=="
            data = root / "process/Workeeper.xcresult/Data"
            data.mkdir(parents=True)
            payload = data / name
            payload.touch()
            allowed = empty_xcresult_payloads(root)
            row, = inventory([payload], allowed_empty=allowed)
            self.assertEqual((row["path"], row["size"], row["sha256"]),
                             (str(payload), 0, hashlib.sha256(b"").hexdigest()))
            for path in (root / "process/summary.json", data / "data.0~other", root / name):
                path.touch()
                with self.assertRaisesRegex(ValueError, "empty required evidence"):
                    inventory([path], allowed_empty=allowed)

    def setUp(self):
        self.udid = "8ba0d52c-d4da-4d5e-9ddd-48a2edd61574"
        self.device = {"deviceId": self.udid, "architecture": "arm64", "platform": "iOS Simulator"}
        self.summary = {"devicesAndConfigurations": [{"device": self.device}], "result": "Passed",
                        "totalTestCount": len(REQUIRED), "passedTests": len(REQUIRED), "failedTests": 0,
                        "expectedFailures": 0, "skippedTests": 0}
        self.nodes = {"devices": [self.device], "testNodes": [
            {"nodeType": "Test Case", "result": "Passed",
             "nodeIdentifierURL": "test://com.apple.xcode/Workeeper/" + identity} for identity in sorted(REQUIRED)
        ]}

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

    def test_aggregate_replays_each_raw_bundle_and_rejects_swapped_or_unreadable_results(self):
        with TemporaryDirectory() as tmp:
            folder = Path(tmp)
            for view, data in (("summary", self.summary), ("tests", self.nodes)):
                (folder / f"{view}.json").write_text(json.dumps(data))
            bundle = "Recovery.xcresult"
            with patch("ios_app_results.subprocess.check_output") as extract:
                extract.side_effect = [json.dumps(self.summary), json.dumps(self.nodes)]
                self.assertEqual(replay_bundle(folder, bundle), [self.summary, self.nodes])
                for view, call in zip(("summary", "tests"), extract.call_args_list):
                    self.assertEqual(call.args[0], ["xcrun", "xcresulttool", "get", "test-results", view,
                                                     "--path", str(folder / bundle)])
                extract.side_effect = [json.dumps(dict(self.summary, result="Failed"))]
                with self.assertRaisesRegex(ValueError, "archived summary differs"):
                    replay_bundle(folder, bundle)
                extract.side_effect = [json.dumps(self.summary), json.dumps(dict(self.nodes, testNodes=[]))]
                with self.assertRaisesRegex(ValueError, "archived tests differs"):
                    replay_bundle(folder, bundle)
                extract.side_effect = subprocess.CalledProcessError(1, "xcresulttool")
                with self.assertRaises(subprocess.CalledProcessError):
                    replay_bundle(folder, bundle)

    def test_static_embed_requires_executed_link_assembly_resources_and_all_flags(self):
        log = ("Workeeper Gradle :app:ios:embedAndSignAppleFrameworkForXcode --rerun-tasks --no-build-cache "
               "--no-configuration-cache\n> Task :app:ios:linkDebugFrameworkIosSimulatorArm64\n"
               "> Task :app:ios:assembleDebugAppleFrameworkForXcodeIosSimulatorArm64\n"
               "> Task :app:ios:syncComposeResourcesForIos\n> Task :app:ios:embedAndSignAppleFrameworkForXcode SKIPPED\n"
               "300 actionable tasks: 300 executed\n")
        self.assertEqual(validate_embed(log), "300 actionable tasks: 300 executed")
        for altered in (log.replace("--no-build-cache", ""), log.replace("Arm64\n", "Arm64 FROM-CACHE\n"),
                        log.replace("300 executed", "299 executed, 1 up-to-date")):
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
                patch.object(run_ios_app.subprocess, "run",
                             return_value=subprocess.CompletedProcess(["ps"], 0, stdout=ps_output, stderr="")):
            self.assertEqual(run_ios_app.kotlin_daemon_pids(), [101, 202])
            self.assertEqual(run_ios_app.gradle_daemon_pids(), [505])

    def test_stop_build_daemons_runs_gradle_stop_and_terminates_cleanly_without_sigkill(self):
        kills = []
        pid_polls = iter([[101, 202], []])
        with patch.object(run_ios_app.subprocess, "run",
                          return_value=subprocess.CompletedProcess(["./gradlew", "--stop"], 0, stdout="")) as gradle_stop, \
                patch.object(run_ios_app, "kotlin_daemon_pids", side_effect=lambda: next(pid_polls)), \
                patch.object(run_ios_app, "gradle_daemon_pids", return_value=[]), \
                patch.object(run_ios_app.os, "kill", side_effect=lambda pid, sig: kills.append((pid, sig))), \
                patch.object(run_ios_app.time, "sleep"):
            run_ios_app.stop_build_daemons()
        gradle_stop.assert_called_once_with(
            ["./gradlew", "--stop"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=30,
        )
        self.assertEqual(kills, [(101, signal.SIGTERM), (202, signal.SIGTERM)])

    def test_stop_build_daemons_waits_for_gradle_daemon_drain_without_signaling_it(self):
        gradle_polls = iter([[777], [777], []])
        sleeps = []
        with patch.object(run_ios_app.subprocess, "run",
                          return_value=subprocess.CompletedProcess(["./gradlew", "--stop"], 0, stdout="1 Daemon stopped\n")), \
                patch.object(run_ios_app, "kotlin_daemon_pids", return_value=[]), \
                patch.object(run_ios_app, "gradle_daemon_pids", side_effect=lambda: next(gradle_polls)), \
                patch.object(run_ios_app.os, "kill") as kill, \
                patch.object(run_ios_app.time, "sleep", side_effect=lambda s: sleeps.append(s)):
            run_ios_app.stop_build_daemons()
        kill.assert_not_called()
        self.assertEqual(len(sleeps), 2)

    def test_stop_build_daemons_noop_when_no_kotlin_daemons_and_tolerates_gradle_timeout(self):
        with patch.object(run_ios_app.subprocess, "run", side_effect=subprocess.TimeoutExpired(["./gradlew", "--stop"], 30)), \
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

        with patch.object(run_ios_app.subprocess, "run",
                          return_value=subprocess.CompletedProcess(["./gradlew", "--stop"], 0, stdout="")), \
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
                    with run_ios_app.device("entry", "runtime", boot=boot) as udid:
                        self.assertEqual(udid, "UDID-1")
                        raise RuntimeError("boom")
            expected_commands = [("xcrun", "simctl", "create", "Workeeper-app-123-2-entry",
                                  "com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro", "runtime")]
            if boot:
                expected_commands.extend([
                    ("xcrun", "simctl", "boot", "UDID-1"),
                    ("xcrun", "simctl", "bootstatus", "UDID-1", "-b"),
                ])
            expected_commands.append(("xcrun", "simctl", "delete", "UDID-1"))
            self.assertEqual(commands, expected_commands)
            self.assertEqual(cleanup, [("xcrun", "simctl", "shutdown", "UDID-1")])

    def test_exercise_builds_shutdown_stops_daemons_then_boots_and_tests(self):
        for role in ("entry", "empty"):
            events = []
            with self.subTest(role=role), TemporaryDirectory() as tmp:
                root = Path(tmp)
                app_dir = root / "installed"
                app_dir.mkdir()
                build_root = root / "derived"
                build_root.mkdir()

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
                        patch.object(run_ios_app, "device", side_effect=fake_device), \
                        patch.object(run_ios_app, "isolated_source", return_value=nullcontext()), \
                        patch.object(run_ios_app, "run", side_effect=fake_run), \
                        patch.object(run_ios_app, "stop_build_daemons",
                                     side_effect=lambda: events.append(("stop_build_daemons",))), \
                        patch.object(run_ios_app, "validate_embed",
                                     side_effect=lambda log: events.append(("validate_embed",)) or "10 executed"), \
                        patch.object(run_ios_app, "boot_device",
                                     side_effect=lambda udid: events.append(("boot_device", udid))), \
                        patch.object(run_ios_app, "owned_simulator_runtime",
                                     side_effect=lambda udid, inv: events.append(("owned_simulator_runtime", udid)) or {"simulator": udid}), \
                        patch.object(run_ios_app, "command", side_effect=fake_command), \
                        patch.object(run_ios_app, "write_photo",
                                     side_effect=lambda p: events.append(("write_photo", p.name))), \
                        patch.object(run_ios_app, "views",
                                     side_effect=lambda b, d: events.append(("views",)) or ({}, {})), \
                        patch.object(run_ios_app, "validate",
                                     side_effect=lambda *a: events.append(("validate",)) or {}), \
                        patch.object(run_ios_app.shutil, "rmtree"):
                    run_ios_app.exercise(role, "runtime", build_root)

            expected = [
                ("device", role, False),
                ("run", "build-for-testing", 0),
                ("stop_build_daemons",),
                ("validate_embed",),
                ("boot_device", f"udid-{role}"),
                ("command", ("xcrun", "simctl", "list")),
                ("owned_simulator_runtime", f"udid-{role}"),
            ]
            if role == "entry":
                expected.extend([
                    ("write_photo", "Workeeper-picker.png"),
                    ("command", ("xcrun", "simctl", "addmedia")),
                ])
            expected.extend([
                ("run", "test-without-building", 65 if role == "empty" else 0),
                ("views",),
                ("validate",),
            ])
            self.assertEqual(events, expected)

    def test_main_stops_daemons_after_contracts_gradle_run(self):
        import ios_replacement_mutations

        events = []
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            app_dir = root / "installed"
            (root / "kmp-native-identities.json").write_text("[]")

            def fake_command(*args):
                if args[:4] == ("xcrun", "simctl", "list", "runtimes"):
                    return json.dumps({"runtimes": [{"isAvailable": True, "identifier": "com.apple.CoreSimulator.SimRuntime.iOS-26-5", "version": "26.5"}]})
                return ""

            def fake_run(args, log):
                events.append(("run", args[0], log.name))
                log.write_text("contracts")
                return 0

            def fake_exercise(role, runtime, build_root):
                events.append(("exercise", role))
                if role == "positive":
                    (app_dir / "positive").mkdir(parents=True, exist_ok=True)
                    (app_dir / "positive/build.log").write_text("positive")

            with patch.dict(os.environ, {"RUNNER_TEMP": str(root)}), \
                    patch.object(run_ios_app, "ROOT", root), \
                    patch.object(run_ios_app, "APP", app_dir), \
                    patch.object(run_ios_app, "provenance", return_value={"source_tree": "tree"}), \
                    patch.object(run_ios_app, "command", side_effect=fake_command), \
                    patch.object(run_ios_app, "run", side_effect=fake_run), \
                    patch.object(run_ios_app, "executed",
                                 side_effect=lambda text: events.append(("executed", text)) or "10 actionable tasks: 10 executed"), \
                    patch.object(run_ios_app, "stop_build_daemons",
                                 side_effect=lambda: events.append(("stop_build_daemons",))), \
                    patch.object(run_ios_app.subprocess, "check_output", return_value=b""), \
                    patch.object(run_ios_app, "load_model", return_value=[]), \
                    patch.object(run_ios_app, "separate_builds", return_value=nullcontext()), \
                    patch.object(run_ios_app, "exercise", side_effect=fake_exercise), \
                    patch.object(run_ios_app, "exercise_replacements",
                                 side_effect=lambda *a: events.append(("exercise_replacements",))), \
                    patch.object(run_ios_app, "device", return_value=nullcontext("udid-controls")), \
                    patch.object(ios_replacement_mutations, "run_mutations",
                                 side_effect=lambda *a: events.append(("run_mutations",))), \
                    patch.object(run_ios_app, "inventory", return_value=[]), \
                    patch.object(run_ios_app, "empty_xcresult_payloads", return_value=set()):
                run_ios_app.main()

        self.assertEqual(events[:5], [
            ("run", "xcodebuild", "project.log"),
            ("run", "./gradlew", "contracts.log"),
            ("executed", "contracts"),
            ("stop_build_daemons",),
            ("exercise", "entry"),
        ])
