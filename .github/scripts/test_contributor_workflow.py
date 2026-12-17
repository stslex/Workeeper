"""Exercise the installed hook in isolation and evaluate checked-in workflow decisions."""

import os
from pathlib import Path
import shlex
import subprocess
import tempfile
import unittest

from workflow_expressions import evaluate, load_workflow


ROOT = Path(__file__).resolve().parents[2]
WORKFLOWS = ROOT / ".github/workflows"


class StagedSelectionTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.repo = Path(directory.name)
        # Git exports index and directory overrides when a caller is itself a hook.
        self.env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        self.env.update(GIT_CONFIG_GLOBAL=os.devnull, GIT_CONFIG_NOSYSTEM="1")
        self.git("init", "--quiet")
        self.git("config", "diff.renames", "true")
        (self.repo / "Original.kt").write_text("class Original\n")
        self.git("add", "Original.kt")
        self.git("-c", "user.name=Test", "-c", "user.email=test@example.invalid", "commit", "-qm", "seed")
        wrapper = self.repo / "gradlew"
        wrapper.write_text('#!/bin/sh\necho "$*" >> calls\n')
        wrapper.chmod(0o755)
        (self.repo / "calls").touch()

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.repo, env=self.env, text=True)

    def hook_calls(self):
        subprocess.run(["sh", ROOT / ".githooks/pre-commit"], cwd=self.repo, env=self.env,
                       check=True, stdout=subprocess.PIPE)
        return (self.repo / "calls").read_text().splitlines()

    def test_rename_only_runs_detekt_once(self):
        self.git("mv", "Original.kt", "Moved.kt")
        self.assertEqual(self.git("diff", "--cached", "--name-status"), "R100\tOriginal.kt\tMoved.kt\n")
        self.assertEqual(self.hook_calls(), ["detekt --no-configuration-cache --quiet"])

    def test_documentation_only_skips_gradle_even_with_unstaged_kotlin(self):
        (self.repo / "Original.kt").write_text("class Changed\n")
        (self.repo / "guide.md").write_text("# Guide\n")
        self.git("add", "guide.md")
        self.assertEqual(self.hook_calls(), [])


class ContributorWorkflowTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.workflow = load_workflow(WORKFLOWS / "android_build_unified.yml")
        cls.jobs = cls.workflow["jobs"]

    def unconditional_steps(self, job):
        self.assertNotIn("if", job)
        self.assertFalse(job.get("continue-on-error"))
        return [s for s in job["steps"] if "if" not in s and not s.get("continue-on-error")]

    def gradle_step(self, steps, task):
        # Match a complete command, including shell continuations in the iOS job.
        commands = [
            (step, shlex.split(line))
            for step in steps
            for line in step.get("run", "").replace("\\\n", " ").splitlines()
            if line.strip().startswith("./gradlew ")
        ]
        (step, command), = (item for item in commands if item[1][:2] == ["./gradlew", task])
        options = {
            "-PciVerification=true", "--build-cache", "--no-build-cache", "--max-workers=2",
            "--no-configuration-cache", "--full-stacktrace", "--console=plain", "--continue",
        }
        self.assertFalse(set(command[2:]) - options, command)
        self.assertFalse(step.get("continue-on-error"))
        return step

    def test_pr_static_job_runs_both_analyzers_unconditionally(self):
        self.assertIsNone(self.workflow["on"]["pull_request"])
        steps = self.unconditional_steps(self.jobs["android-static-analysis"])
        for task in ("detekt", "lintDebug"):
            self.gradle_step(steps, task)

    def test_native_miss_builds_on_pr_without_publishing(self):
        expected = {"android-assembly-goldens", "kmp-ios-kit-smoke"}
        writers = []
        for name, job in self.jobs.items():
            for step in job.get("steps", []):
                action = step.get("uses", "").split("@")[0]
                self.assertNotEqual(action, "actions/cache", "combined action saves implicitly")
                if action == "actions/cache/save":
                    self.assertEqual(step["with"]["path"], "~/.konan")
                    writers.append(name)
                elif action != "gradle/actions/setup-gradle":
                    continue
                for event, ref, hit in (
                    ("pull_request", "refs/pull/42/merge", ""),
                    ("pull_request", "refs/heads/dev", "false"),
                    ("workflow_dispatch", "refs/heads/dev", ""),
                    ("workflow_call", "refs/heads/dev", ""),
                    ("push", "refs/heads/dev", ""),
                    ("push", "refs/heads/master", ""),
                    ("push", "refs/heads/master", "true"),
                ):
                    context = {"github.event_name": event, "github.ref": ref, "steps.konan.outputs.cache-hit": hit}
                    with self.subTest(job=name, action=action, event=event, ref=ref, hit=hit):
                        producer = event == "push" and name in expected
                        if action == "actions/cache/save":
                            self.assertEqual(evaluate(step["if"], context), producer and hit != "true")
                        else:
                            flag = step["with"]["cache-read-only"]
                            readonly = flag if isinstance(flag, bool) else evaluate(flag, context)
                            self.assertEqual(readonly, not producer)
        self.assertCountEqual(writers, expected)
        for name, task in (("android-assembly-goldens", "assembleDebug"),
                           ("kmp-ios-kit-smoke", ":compileKmpIosPrChecks")):
            steps = self.jobs[name]["steps"]
            restore, = (s for s in steps if s.get("id") == "konan")
            self.assertTrue(restore["uses"].startswith("actions/cache/restore@"))
            self.assertFalse(restore["with"].get("fail-on-cache-miss"))
            build = self.gradle_step(steps, task)
            self.assertLess(steps.index(restore), steps.index(build))
            self.assertTrue(evaluate(build.get("if", "true"), {
                "steps.konan.outputs.cache-hit": "", "steps.selector.outputs.mode": "compile-only",
            }))

    def test_master_push_proposes_sync_into_dev(self):
        workflow = load_workflow(WORKFLOWS / "sync_master_to_dev.yml")
        self.assertEqual(workflow["on"]["push"], {"branches": ["master"]})
        steps = self.unconditional_steps(workflow["jobs"]["sync"])
        checkout, = (s for s in steps if s.get("uses", "").startswith("actions/checkout@"))
        create, = (s for s in steps if s.get("uses", "").startswith("peter-evans/create-pull-request@"))
        self.assertEqual(checkout["with"]["ref"], "dev")
        between = steps[steps.index(checkout) + 1:steps.index(create)]
        commands = [line.strip() for s in between for line in s.get("run", "").splitlines() if line.strip()]
        self.assertEqual(commands, ["git fetch origin master", "git reset --hard origin/master"])
        self.assertEqual(create["with"]["base"], "dev")
        self.assertEqual(create["with"]["branch"], "chore/sync-master-to-dev")
        self.assertTrue(create["with"]["token"])

    def test_copilot_installs_the_contract_workflows_pinned_openspec(self):
        def pin(file, name):
            job = load_workflow(WORKFLOWS / file)["jobs"][name]
            installs = [s["run"].strip() for s in self.unconditional_steps(job)
                        if "@fission-ai/openspec" in s.get("run", "")]
            command, = installs
            self.assertRegex(command, r"^npm install -g @fission-ai/openspec@\d+\.\d+\.\d+$")
            return command.rsplit("@", 1)[1]

        self.assertEqual(pin("copilot-setup-steps.yml", "copilot-setup-steps"),
                         pin("openspec.yml", "contracts"))
