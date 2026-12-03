"""Run Apple restore controls using the repository's byte-restoring mutation harness."""
import contextlib
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import shutil
import stat
import subprocess
import time
import xml.etree.ElementTree as ET

from ios_app_results import executed, require

IOS = Path("app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios")
RUNTIME, REPLAY = IOS / "IosRuntime.kt", IOS / "IosReplacementPreflight.kt"
PHASE = "        if (attempt.phase == RestoreAttempt.Phase.Committed) {"
INSTALL = "            withContext(Dispatchers.IO) { files.install(name) }"
ADMISSION = "        useDatabase(id) {\n            val db = checkNotNull(database)"
CONTROLS = {
    "admission": (RUNTIME, "directExerciseReadHoldsFirstLeaseThroughChildCleanup", "Refresh escaped an independent direct DAO lease",
                  ADMISSION, "        check(id == currentId())\n        coroutineScope {\n            val db = checkNotNull(database)"),
    "prepared": (REPLAY, "preparedAfterRenameRestoresLateOriginal", "Post-rename Prepared did not recover A", PHASE,
                 "        if (attempt.phase == RestoreAttempt.Phase.Prepared) {\n"
                 "            check(journal.recordAttemptCommitted(attempt.id))\n"
                 "            return recoverRestore(attempt.copy(phase = RestoreAttempt.Phase.Committed), current())\n"
                 "        }\n" + PHASE),
    "substitute": (REPLAY, "compensationUsesExactUndoEvenWithPriorActivePointer", "Compensation substituted unrelated P for N",
                   INSTALL, "            withContext(Dispatchers.IO) { files.install(state.activeUndo?.let { files.undo(it.ref) } ?: name) }"),
    "committed": (REPLAY, "durableCommitKeepsIncomingRowsAndActivatesOnlyNewUndo", "Durable commit was rolled back",
                  PHASE, "        if (attempt.phase == RestoreAttempt.Phase.Prepared) {"),
}


def report(folder, name, negative, assertion):
    xml = ET.parse(folder / "test.xml").getroot()
    test, = xml.findall("testcase")
    require(test.get("name") == name + "[iosSimulatorArm64]" and xml.get("skipped") == xml.get("errors") == "0",
            "wrong Apple control identity")
    require(int(xml.get("failures")) == int(negative), "unexpected Apple control verdict")
    if negative:
        failure = test.find("failure")
        require(failure is not None and assertion in failure.attrib["message"], "wrong Apple mutation assertion")
    code = json.loads((folder / "exit.json").read_text())
    require(code == int(negative), "unexpected Apple control Gradle exit")
    return executed((folder / "gradle.log").read_text())


def validate_mutations(root, tree):
    for label, (source, identity, message, find, replace) in CONTROLS.items():
        info = json.loads((root / label / "source.json").read_text())
        require(info["tree"] == tree and info["path"] == str(source), "wrong control source")
        original = subprocess.check_output(
            ["git", "show", tree + ":" + source.as_posix()], cwd=Path(__file__).resolve().parents[2],
        )
        require(original.count(find.encode()) == 1, "control anchor differs from accepted tree")
        digest = lambda b: hashlib.sha256(b).hexdigest()
        require(info["before"] == info["restored"] == digest(original) and
                info["mutated"] == digest(original.replace(find.encode(), replace.encode())), "incorrect mutant or restoration")
        for step in ("green", "red", "restored"):
            report(root / label / step, identity, step == "red", message)


def run_mutations(root, tree):
    require(os.environ.get("GITHUB_ACTIONS") == "true", "hosted controls require a disposable Actions checkout")
    harness_path = Path("documentation/mockups/mutation_harness.py")
    spec = importlib.util.spec_from_file_location("mutation_harness", harness_path)
    harness = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(harness)
    for label, (source, name, assertion, old, new) in CONTROLS.items():
        original = source.read_bytes()
        mode = stat.S_IMODE(source.stat().st_mode)
        require(original == subprocess.check_output(["git", "show", tree + ":" + source.as_posix()]),
                "working control file differs from the tested tree")
        fingerprints = {"tree": tree, "path": str(source), "before": hashlib.sha256(original).hexdigest()}
        task = ":app:ios:iosSimulatorArm64Test --tests *" + name
        for step in ("green", "red", "restored"):
            directory = root / label / step
            directory.mkdir(parents=True)
            started = time.time_ns()
            def record(proc):
                (directory / "gradle.log").write_text(proc.stdout + proc.stderr)
                (directory / "exit.json").write_text(json.dumps(proc.returncode))
                (directory / "args.json").write_text(json.dumps(proc.args))
                fingerprints["mutated"] = hashlib.sha256(source.read_bytes()).hexdigest()
            if step == "red":
                with (directory / "harness.log").open("x") as output, contextlib.redirect_stdout(output):
                    verdict = harness.case(label, str(source), old, new, task, record=record)
                require("RED (1 test" in verdict, "mutation harness did not observe the intended compiled failure")
                require(source.read_bytes() == original and stat.S_IMODE(source.stat().st_mode) == mode,
                        "mutation harness did not exactly restore source")
                fingerprints["restored"] = hashlib.sha256(source.read_bytes()).hexdigest()
            else:
                args = ["./gradlew", *task.split(), "--rerun-tasks", "--no-build-cache", "--no-configuration-cache", "--console=plain"]
                with (directory / "gradle.log").open("x") as log:
                    result = subprocess.run(args, stdout=log, stderr=subprocess.STDOUT)
                (directory / "exit.json").write_text(json.dumps(result.returncode))
                (directory / "args.json").write_text(json.dumps(args))
            xml, = Path("app/ios/build/test-results/iosSimulatorArm64Test").glob("TEST-*.xml")
            require(xml.stat().st_mtime_ns > started, "stale Apple control XML")
            shutil.copyfile(xml, directory / "test.xml")
            report(directory, name, step == "red", assertion)
        (root / label / "source.json").write_text(json.dumps(fingerprints, indent=2))
    validate_mutations(root, tree)
