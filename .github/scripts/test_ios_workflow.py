"""Evaluate the unified workflow's mode and step conditions as data."""
from pathlib import Path
import unittest

from workflow_expressions import evaluate, load_workflow


WORKFLOW = Path(__file__).resolve().parents[1] / "workflows" / "android_build_unified.yml"


class IosWorkflowTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        workflow = load_workflow(WORKFLOW)
        cls.triggers = workflow["on"]
        cls.job = workflow["jobs"]["kmp-ios-kit-smoke"]
        cls.steps = cls.job["steps"]
        cls.selector, = (s for s in cls.steps if s.get("id") == "selector")
        cls.direct = cls.job["env"]["DIRECT_WORKFLOW"]

    def mode(self, **overrides):
        ref = "refs/pull/42/merge"
        workflow = f"owner/repo/.github/workflows/{WORKFLOW.name}@{ref}"
        context = {
            "github.event_name": "pull_request",
            "github.ref": ref,
            "github.event.pull_request.number": 42,
            "github.event.pull_request.head.sha": "b" * 40,
            "github.event.pull_request.base.ref": "dev",
            "github.base_ref": "dev",
            "github.workflow_ref": workflow,
            "env.DIRECT_WORKFLOW": self.direct.replace("${{ github.repository }}", "owner/repo")
                                             .replace("${{ github.ref }}", ref),
            "inputs.ref": "",
        }
        context.update(overrides)
        env = self.selector["env"]
        mode = evaluate(env["MODE"], context)
        target = evaluate(env["TARGET"], context)
        # Interpret only the known case-sensitive guard. Never execute workflow source.
        commands = self.selector["run"].splitlines()
        guard = 'if [[ "$TARGET" != dev || "$GITHUB_BASE_REF" != dev ]]; then MODE=full; fi'
        output = 'echo "mode=$MODE" >> "$GITHUB_OUTPUT"'
        self.assertIn(guard, commands)
        self.assertLess(commands.index(guard), commands.index(output))
        return mode if target == context["github.base_ref"] == "dev" else "full"

    def test_only_direct_dev_pr_selects_compile_only(self):
        self.assertEqual(self.mode(), "compile-only")
        for overrides in (
            {"github.event_name": "push"}, {"github.event_name": "workflow_dispatch"},
            {"github.event_name": "workflow_call"}, {"github.event_name": "pull_request_target"},
            {"github.event.pull_request.number": ""}, {"github.event.pull_request.head.sha": ""},
            {"github.event.pull_request.base.ref": ""}, {"github.base_ref": ""},
            {"github.event.pull_request.base.ref": "DEV"}, {"github.base_ref": "Dev"},
            {"github.event.pull_request.base.ref": "Dev", "github.base_ref": "Dev"},
            {"github.event.pull_request.base.ref": "master", "github.base_ref": "master"},
            {"github.event.pull_request.base.ref": "other", "github.base_ref": "other"},
            {"github.workflow_ref": ""}, {"github.workflow_ref": "owner/repo/.github/workflows/caller.yml@refs/pull/42/merge"},
            {"inputs.ref": "a" * 40}, {"inputs.ref": "refs/heads/dev"},
        ):
            with self.subTest(**overrides):
                self.assertEqual(self.mode(**overrides), "full")

    def test_required_job_and_entry_points(self):
        self.assertEqual(self.job["name"], "KMP iOS kit smoke")
        self.assertEqual(self.job["runs-on"], "macos-26")
        self.assertNotIn("if", self.job)
        self.assertEqual(self.triggers["push"], {"branches": ["master", "dev"]})
        self.assertIsNone(self.triggers["pull_request"])
        self.assertIsNone(self.triggers["workflow_dispatch"])
        self.assertEqual(list(self.triggers["workflow_call"]["inputs"]), ["ref"])
        checkout, = (s for s in self.steps if s.get("uses", "").startswith("actions/checkout@"))
        self.assertEqual(checkout["with"]["ref"], "${{ inputs.ref || github.sha }}")

    def test_runtime_steps_and_upload_are_full_only(self):
        for mode in ("compile-only", "full", ""):
            full = mode != "compile-only"
            context = {
                "steps.selector.outputs.mode": mode,
                "steps.native.outcome": "failure" if full else "skipped",
                "github.event_name": "workflow_dispatch" if full else "pull_request",
                "github.ref": "refs/heads/dev" if full else "refs/pull/42/merge",
                "steps.konan.outputs.cache-hit": "false",
            }
            selected = [s for s in self.steps if evaluate(s.get("if", "true"), context)]
            commands = "\n".join(s.get("run", "") for s in selected)
            self.assertEqual(commands.count(":compileKmpIosPrChecks"), int(not full))
            self.assertEqual(commands.count(":verifyKmpIosSimulatorTests"), int(full))
            self.assertEqual(commands.count("source .github/scripts/with_ios_simulator.sh"), int(full))
            self.assertNotRegex(commands, r"simctl (create|boot|shutdown|delete)|test-without-building|linkDebugTest")
            self.assertIn("generic/platform=iOS Simulator", commands)
            self.assertIn("EXCLUDED_ARCHS=x86_64 WORKKEEPER_CI_GRADLE=YES build-for-testing", commands)
            self.assertIn("check_ios_products.sh", commands)
            upload, = (s for s in self.steps if s.get("uses", "").startswith("actions/upload-artifact@"))
            self.assertEqual(upload in selected, full)
            self.assertEqual(evaluate(upload["if"], context, success=False), full)
            self.assertEqual(upload["with"]["if-no-files-found"], "error")
