from contextlib import redirect_stdout
from io import StringIO
from itertools import product
from pathlib import Path
import unittest

from release_pr_guard import decide
from workflow_expressions import evaluate, load_workflow


WORKFLOW = Path(__file__).resolve().parents[1] / "workflows" / "android_deploy_prod.yml"
RESULTS = ("success", "skipped", "failure", "cancelled")
FLAGS = tuple(product((False, True), repeat=2))
EXPECTED = {
    (False, False): ("success", "success", "success"),
    (True, False): ("skipped", "success", "success"),
    (False, True): ("success", "skipped", "skipped"),
    (True, True): ("skipped", "skipped", "skipped"),
}
INVALID = (
    {"guard": "failure"}, {"guard": "skipped"}, {"guard": "cancelled"},
    {"guard": ""}, {"sha": ""}, {"cancelled": True},
)


class ProductionRetryTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        workflow = load_workflow(WORKFLOW)
        cls.inputs = workflow["on"]["workflow_dispatch"]["inputs"]
        cls.jobs = workflow["jobs"]

    def scheduled(self, name, flags, *, guard="success", sha="a" * 40, cancelled=False, **results):
        job = self.jobs[name]
        needs = job["needs"]
        if isinstance(needs, str):
            needs = [needs]
        results["guard"] = guard
        context = {
            "inputs.skip_buid_checks": flags[0],
            "inputs.skip_ui_tests": flags[1],
            "needs.guard.outputs.sha": sha,
            **{f"needs.{key}.result": results[key] for key in needs},
        }
        success = all(results[key] == "success" for key in needs)
        return evaluate(job["if"], context, success=success, cancelled=cancelled)

    def test_retry_inputs_dependencies_and_pinned_revision(self):
        for flag in ("skip_buid_checks", "skip_ui_tests"):
            self.assertEqual(self.inputs[flag]["type"], "boolean")
            self.assertIs(self.inputs[flag]["default"], False)
        self.assertEqual(self.jobs["guard"]["outputs"]["sha"], "${{ steps.resolve.outputs.sha }}")
        pin = "${{ needs.guard.outputs.sha }}"
        for name, workflow, needs in (
            ("build", "android_build_unified", ["guard"]),
            ("ui_tests", "ui_tests", ["guard", "build"]),
            ("ios_ui_tests", "ios_ui_tests", ["guard", "build"]),
            ("deploy_wear", "android_deploy_wear", ["guard", "deploy"]),
        ):
            job = self.jobs[name]
            self.assertEqual(job["uses"], f"./.github/workflows/{workflow}.yml")
            self.assertCountEqual([job["needs"]] if isinstance(job["needs"], str) else job["needs"], needs)
            self.assertEqual(job["with"]["ref"], pin)
        self.assertEqual(self.jobs["ui_tests"]["with"]["test_suite"], "smoke")
        deploy = self.jobs["deploy"]
        self.assertCountEqual(deploy["needs"], ["guard", "build", "ui_tests", "ios_ui_tests"])
        self.assertEqual(deploy["environment"], "production")
        checkout, = (step for step in deploy["steps"] if step.get("uses", "").startswith("actions/checkout@"))
        self.assertEqual(checkout["with"]["ref"], pin)

    def test_guard_pins_dispatch_commit_and_rejects_moved_release_pr(self):
        dispatched, moved = "a" * 40, "b" * 40
        branch = "refs/heads/release/release-v.1.2.3"
        context = {"github.sha": dispatched, "github.ref": branch}
        steps = self.jobs["guard"]["steps"]
        checkout, = (s for s in steps if s.get("uses", "").startswith("actions/checkout@"))
        selected = evaluate(checkout["with"]["ref"], context)
        pinned = moved if selected == branch else selected
        pr = {"number": 42, "mergeable": "MERGEABLE", "mergeStateStatus": "CLEAN"}
        with redirect_stdout(StringIO()):
            stable, _ = decide({**pr, "headRefOid": dispatched}, pinned)
            advanced, _ = decide({**pr, "headRefOid": moved}, pinned)
        self.assertEqual((pinned, stable, advanced), (dispatched, "PASS", "FAIL"))
        for job, source in (("guard", "steps.resolve.outputs.sha"), ("deploy", "needs.guard.outputs.sha")):
            check, = (s for s in self.jobs[job]["steps"] if "release_pr_guard.py" in s.get("run", ""))
            self.assertEqual(evaluate(check["env"]["PINNED_SHA"], {source: pinned}), pinned)
            self.assertIn('--head "$PINNED_SHA"', check["run"])

    def test_guard_checks_nonempty_dispatch_sha_before_export(self):
        # Inspect the fixed shell guard as data. Never execute a deploy step.
        resolve, = (s for s in self.jobs["guard"]["steps"] if s.get("id") == "resolve")
        self.assertEqual(resolve.get("env", {}).get("EVENT_SHA"), "${{ github.sha }}")
        commands = [line.strip() for line in resolve["run"].splitlines()]
        required = [
            'sha="$(git rev-parse HEAD)"',
            'if [[ -z "$EVENT_SHA" || "$sha" != "$EVENT_SHA" ]]; then',
            "exit 1",
            "fi",
            'echo "sha=$sha" >> "$GITHUB_OUTPUT"',
        ]
        self.assertEqual([line for line in commands if line in required], required)

    def test_skipping_only_build_requires_both_suites(self):
        flags = (True, False)
        android = self.scheduled("ui_tests", flags, build="skipped")
        ios = self.scheduled("ios_ui_tests", flags, build="skipped")
        deploy = self.scheduled("deploy", flags, build="skipped", ui_tests="skipped", ios_ui_tests="skipped")
        self.assertEqual((android, ios, deploy), (True, True, False))

    def test_scheduling(self):
        for state, flags, result in product(({}, *INVALID), FLAGS, RESULTS):
            with self.subTest(state=state, flags=flags, result=result):
                build, android, ios = EXPECTED[flags]
                self.assertEqual(self.scheduled("build", flags, **state), not state and build == "success")
                for name, suite in (("ui_tests", android), ("ios_ui_tests", ios)):
                    expected = not state and result == build and suite == "success"
                    self.assertEqual(self.scheduled(name, flags, build=result, **state), expected)
                self.assertEqual(
                    self.scheduled("deploy_wear", flags, deploy=result, **state),
                    not state and result == "success",
                )

    def test_deploy_eligibility_for_all_256_combinations(self):
        for state in ({}, *INVALID):
            with self.subTest(state=state):
                accepted = {
                    (flags, (build, android, ios))
                    for flags, build, android, ios in product(FLAGS, RESULTS, RESULTS, RESULTS)
                    if self.scheduled("deploy", flags, build=build, ui_tests=android, ios_ui_tests=ios, **state)
                }
                self.assertEqual(accepted, set() if state else set(EXPECTED.items()))


if __name__ == "__main__":
    unittest.main()
