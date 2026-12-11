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

TASK = ":app:ios:iosSimulatorArm64Test"
FLAGS = ["--rerun-tasks", "--no-build-cache", "--no-configuration-cache", "--console=plain"]
RESULTS = Path("app/ios/build/test-results/iosSimulatorArm64Test")


def gradle_args(labels):
    filters = [arg for label in labels for arg in ("--tests", "*" + CONTROLS[label][1])]
    return ["./gradlew", TASK, *filters, *FLAGS]


def write_json(path, value):
    path.write_text(json.dumps(value, indent=2))


def capture_xml(folder, started):
    finished = time.time_ns()
    mtimes = {}
    for xml in RESULTS.glob("TEST-*.xml"):
        mtime = xml.stat().st_mtime_ns
        if mtime > started:
            shutil.copy2(xml, folder / xml.name)
            mtimes[xml.name] = mtime
    write_json(folder / "times.json", {"started_ns": started, "finished_ns": finished, "xml_mtime_ns": mtimes})


def validate_suite(path, suite, expected, negative):
    xml = ET.parse(path).getroot()
    require(xml.tag == "testsuite" and xml.get("name") == suite and xml.find(".//testsuite") is None and
            xml.get("tests") == str(len(expected)) and xml.get("errors") == xml.get("skipped") == "0" and
            xml.get("failures") == str(int(negative)), "unexpected Apple control suite or verdict")
    tests = xml.findall("testcase")
    require(xml.findall(".//testcase") == tests and len(tests) == len(expected) and
            {test.get("name") for test in tests} == set(expected), "wrong Apple control identities")
    for test in tests:
        require(test.get("classname") == suite and test.find("error") is None and test.find("skipped") is None,
                "incorrect, errored or skipped Apple control")
        failures = test.findall("failure")
        require(len(failures) == int(negative), "unexpected Apple control testcase verdict")
        if negative:
            require(expected[test.get("name")] in failures[0].get("message", ""), "wrong Apple mutation assertion")


def report(folder, labels, previous_end=0):
    negative = folder.name == "red"
    suites = {}
    for label in labels:
        source, identity, assertion, _, _ = CONTROLS[label]
        suite = "iosSimulatorArm64Test.io.github.stslex.workeeper.app.ios." + source.stem + "Test"
        suites.setdefault(suite, {})[identity + "[iosSimulatorArm64]"] = assertion

    files = {"gradle.log", "args.json", "exit.json", "times.json", *("TEST-" + s + ".xml" for s in suites)}
    if negative:
        files.add("harness.log")
    if folder.name == "restored":
        files.add("sources.json")
    require({p.name for p in folder.iterdir()} == files, f"incorrect control evidence in {folder}")
    require(json.loads((folder / "args.json").read_text()) == gradle_args(labels), "unexpected Apple control command")
    require(json.loads((folder / "exit.json").read_text()) == int(negative), "unexpected Apple control Gradle exit")
    log = (folder / "gradle.log").read_text()
    executed(log)
    task = f"> Task {TASK}"
    task_lines = [line for line in log.splitlines() if line == task or line.startswith(task + " ")]
    terminal = task + (" FAILED" if negative else "")
    require(task_lines and task_lines[-1] == terminal and all(line == task for line in task_lines[:-1]),
            "Apple control test task did not execute with the expected verdict")
    if negative:
        label, = labels
        require(f"=== {label} -> RED (1 test(s))" in (folder / "harness.log").read_text().splitlines(),
                "mutation harness did not observe the intended compiled failure")

    times = json.loads((folder / "times.json").read_text())
    started, finished, mtimes = times["started_ns"], times["finished_ns"], times["xml_mtime_ns"]
    require(previous_end <= started < finished and set(mtimes) == {"TEST-" + s + ".xml" for s in suites},
            "incorrect Apple control execution interval or XML inventory")
    for suite, expected in suites.items():
        path = folder / ("TEST-" + suite + ".xml")
        require(started < path.stat().st_mtime_ns == mtimes[path.name] <= finished, "stale Apple control XML")
        validate_suite(path, suite, expected, negative)
    return finished


def digest(data):
    return hashlib.sha256(data).hexdigest()


def tree_sources(tree):
    checkout = Path(__file__).resolve().parents[2]
    return {path: subprocess.check_output(["git", "show", f"{tree}:{path.as_posix()}"], cwd=checkout)
            for path in {control[0] for control in CONTROLS.values()}}


def validate_source(info, tree, control, original):
    source, _, _, old, new = control
    require(info["tree"] == tree and info["path"] == str(source), "wrong control source")
    require(original.count(old.encode()) == 1, "control anchor differs from accepted tree")
    require(info["before"] == info["restored"] == digest(original) and
            info["mutated"] == digest(original.replace(old.encode(), new.encode())), "incorrect mutant or restoration")
    mode = info["before_mode"]
    require(type(mode) is int and 0 <= mode <= 0o7777 and mode == info["restored_mode"], "incorrect restored source mode")


def validate_mutations(root, tree):
    require({p.name for p in root.iterdir()} == {"green", "restored", *CONTROLS}, "incorrect control run layout")
    originals = tree_sources(tree)
    end = report(root / "green", CONTROLS)
    for label, control in CONTROLS.items():
        folder = root / label
        require({p.name for p in folder.iterdir()} == {"red", "source.json"}, f"incorrect {label} control layout")
        validate_source(json.loads((folder / "source.json").read_text()), tree, control, originals[control[0]])
        end = report(folder / "red", [label], end)
    report(root / "restored", CONTROLS, end)
    require(json.loads((root / "restored/sources.json").read_text()) ==
            {str(source): digest(original) for source, original in originals.items()}, "incorrect final restored sources")


def passing_batch(folder):
    folder.mkdir(parents=True)
    args = gradle_args(CONTROLS)
    write_json(folder / "args.json", args)
    started = time.time_ns()
    with (folder / "gradle.log").open("x") as log:
        proc = subprocess.run(args, stdout=log, stderr=subprocess.STDOUT)
    write_json(folder / "exit.json", proc.returncode)
    capture_xml(folder, started)


def run_mutations(root, tree):
    require(os.environ.get("GITHUB_ACTIONS") == "true", "hosted controls require a disposable Actions checkout")
    harness_path = Path("documentation/mockups/mutation_harness.py")
    spec = importlib.util.spec_from_file_location("mutation_harness", harness_path)
    harness = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(harness)
    originals = tree_sources(tree)
    modes = {source: stat.S_IMODE(source.stat().st_mode) for source in originals}

    def checked_sources():
        fingerprints = {}
        for source, original in originals.items():
            current = source.read_bytes()
            require(current == original and stat.S_IMODE(source.stat().st_mode) == modes[source],
                    f"working control file differs from the tested tree or its initial mode: {source}")
            fingerprints[str(source)] = digest(current)
        return fingerprints

    checked_sources()
    passing_batch(root / "green")
    end = report(root / "green", CONTROLS)
    for label, control in CONTROLS.items():
        source, name, _, old, new = control
        original = originals[source]
        current = source.read_bytes()
        mode = stat.S_IMODE(source.stat().st_mode)
        require(current == original and mode == modes[source], "working control file differs before mutation")
        info = {"tree": tree, "path": str(source), "before": digest(current), "before_mode": mode}
        folder = root / label / "red"
        folder.mkdir(parents=True)
        started = time.time_ns()

        def record(proc):
            (folder / "gradle.log").write_text(proc.stdout + proc.stderr)
            write_json(folder / "exit.json", proc.returncode)
            write_json(folder / "args.json", proc.args)
            info["mutated"] = digest(source.read_bytes())

        with (folder / "harness.log").open("x") as output, contextlib.redirect_stdout(output):
            verdict = harness.case(label, str(source), old, new, f"{TASK} --tests *{name}", record=record)
        restored = source.read_bytes()
        info.update(restored=digest(restored), restored_mode=stat.S_IMODE(source.stat().st_mode))
        write_json(folder.parent / "source.json", info)
        require(verdict == "RED (1 test(s))", "mutation harness did not observe the intended compiled failure")
        require(restored == original, "mutation harness did not exactly restore source")
        validate_source(info, tree, control, original)
        capture_xml(folder, started)
        end = report(folder, [label], end)
    passing_batch(root / "restored")
    write_json(root / "restored/sources.json", checked_sources())
    validate_mutations(root, tree)
