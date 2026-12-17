"""Check the live OpenSpec inventory and completion of archived changes."""

import json
from pathlib import Path
import re
import subprocess


def openspec(*args):
    result = subprocess.run(["openspec", *args, "--json"], check=True, stdout=subprocess.PIPE)
    return json.loads(result.stdout)


def compare(label, indexed, expected):
    found = set(indexed)
    if not expected or len(indexed) != len(found) or found != expected:
        raise SystemExit(
            f"{label} inventory mismatch: {len(indexed)} rows, {len(found)} distinct, "
            f"{len(expected)} expected. Missing {sorted(expected - found)}, extra {sorted(found - expected)}"
        )


def require_content(path):
    if not path.is_file() or not path.read_text(encoding="utf-8").strip():
        raise SystemExit(f"Missing or empty baseline artifact: {path}")


def check_baselines(index):
    # The CLI accepts archives without task files. Each initial import used the full schema.
    archives = {
        row["name"]: row for row in openspec("list", "--archived")["changes"]
        if re.fullmatch(r"\d{4}-\d{2}-\d{2}-baseline-.+", row["name"])
    }
    linked = re.findall(r"\]\(changes/archive/([^/]+-baseline-[^/]+)/design\.md\)", index)
    compare("Baseline", linked, set(archives))
    for name, row in archives.items():
        folder = Path("openspec/changes/archive") / name
        for file in (".openspec.yaml", "proposal.md", "design.md", "tasks.md"):
            require_content(folder / file)
        if not 0 < row["totalTasks"] == row["completedTasks"]:
            raise SystemExit(f"Incomplete tasks in {name}")
        proposal = (folder / "proposal.md").read_text(encoding="utf-8")
        declared = re.findall(r"^- `([^`]+)`:", proposal, re.M)
        specs = folder / "specs"
        captured = set()
        for path in specs.rglob("spec.md"):
            require_content(path)
            captured.add(path.parent.relative_to(specs).as_posix())
        compare(name, declared, captured)


def check():
    report = openspec("doctor")
    if not report["root"]["healthy"] or Path(report["root"]["path"]).resolve() != Path.cwd():
        raise SystemExit(report)
    index = Path("openspec/coverage.md").read_text(encoding="utf-8")
    indexed = re.findall(r"\]\(specs/([^()\s]+)/spec\.md\)", index)
    actual = {item["id"] for item in openspec("list", "--specs")["specs"]}
    compare("Capability", indexed, actual)

    settings = Path("settings.gradle.kts").read_text(encoding="utf-8")
    modules = set(re.findall(r'^include\("(:[^"]+)"\)', settings, re.M))
    compare("Gradle module", re.findall(r"^\| `(:[^`]+)` \|", index, re.M), modules)
    workflows = {p.name for p in Path(".github/workflows").glob("*.y*ml")}
    compare("Workflow", re.findall(r"\]\(\.\./\.github/workflows/([^()]+)\)", index), workflows)

    check_baselines(index)
    for owner, contracts in re.findall(r"^\| ([^|\n]+) \| ([^|\n]+) \|$", index, re.M):
        ids = re.findall(r"`([^`]+)`", contracts)
        if (owner.startswith(("`:", "[")) or ids) and (not ids or set(ids) - actual):
            raise SystemExit(f"Invalid contract IDs for {owner}: {ids}")
    for link in re.findall(r"\]\(([^)#]+)\)", index):
        if not link.startswith("https://") and not (Path("openspec") / link).exists():
            raise SystemExit(f"Broken coverage link: {link}")
    for scope in ("--all", "--archived"):
        result = subprocess.run(["openspec", "validate", scope, "--strict", "--no-interactive"])
        if result.returncode:
            raise SystemExit(result.returncode)
    print(f"Verified {len(actual)} capabilities, {len(modules)} modules and {len(workflows)} workflows")


if __name__ == "__main__":
    check()
