import tempfile
import unittest
from pathlib import Path

from check_openspec import check_scenarios


class ScenarioEvidenceTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name).resolve()
        self.inventory = {"history": ["Undo"]}
        self.source = self.root / "HistoryTest.kt"
        self.source.write_text("fun undoKeepsHistory()\n")
        self.page = self.root / "openspec/verification/workouts.md"
        self.page.parent.mkdir(parents=True)
        self.header = "## [history](../specs/history/spec.md)\n"
        self.row = "| Undo | Automated | [HistoryTest.kt](../../HistoryTest.kt) `undoKeepsHistory` | Row survives. |\n"

    def check_rows(self, rows):
        self.page.write_text(self.header + rows)
        return check_scenarios(self.root, self.inventory)

    def test_supported_levels(self):
        self.assertEqual(self.check_rows(self.row), 1)
        self.assertEqual(self.check_rows(self.row.replace("Automated", "Partial")), 1)
        self.assertEqual(self.check_rows("| Undo | Gap | — | Check storage after undo. |"), 1)

    def test_missing_row(self):
        with self.assertRaisesRegex(SystemExit, "Missing .*history.*Undo"):
            self.check_rows("")

    def test_scenario_named_scenario(self):
        self.inventory["history"] = ["Scenario"]
        self.assertEqual(self.check_rows(self.row.replace("Undo", "Scenario")), 1)

    def test_duplicate_row(self):
        with self.assertRaisesRegex(SystemExit, "Scenario inventory mismatch"):
            self.check_rows(self.row * 2)

    def test_missing_anchor(self):
        self.source.write_text("fun anotherTest()\n")
        with self.assertRaisesRegex(SystemExit, "Missing evidence anchor"):
            self.check_rows(self.row)

    def test_missing_source(self):
        with self.assertRaisesRegex(SystemExit, "Invalid evidence path"):
            self.check_rows(self.row.replace("HistoryTest.kt", "MissingTest.kt"))

    def test_status_requires_evidence(self):
        for status in ("Automated", "Partial", "Unknown"):
            with self.subTest(status=status), self.assertRaisesRegex(SystemExit, "Invalid coverage"):
                self.check_rows(f"| Undo | {status} | — | Only a claim. |")

    def test_retired_scenario(self):
        with self.assertRaisesRegex(SystemExit, "extra .*Former"):
            self.check_rows(self.row + self.row.replace("Undo", "Former"))

    def test_repeated_title_in_one_spec(self):
        self.inventory["history"].append("Undo")
        with self.assertRaisesRegex(SystemExit, "Duplicate scenario title"):
            self.check_rows(self.row)


if __name__ == "__main__":
    unittest.main()
