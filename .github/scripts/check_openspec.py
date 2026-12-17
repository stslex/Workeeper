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


def scenario_titles(capability):
    spec = openspec("show", capability, "--type", "spec")
    return [s["name"] for r in spec["requirements"] for s in r["scenarios"]]


def check_scenarios(root, inventory):
    """Compare the live specs with their evidence tables, excluding proposals and archives."""
    tables = root / "openspec/verification"
    expected = set()
    for capability, titles in inventory.items():
        for title in titles:
            key = (capability, title)
            if key in expected:
                raise SystemExit(f"Duplicate scenario title in {capability}: {title}")
            expected.add(key)

    indexed = []
    sources = {}
    for page in sorted(tables.glob("*.md")):
        if page.name == "README.md":
            continue
        capability = None
        for number, line in enumerate(page.read_text(encoding="utf-8").splitlines(), 1):
            where = f"{page}:{number}"
            if line.startswith("## "):
                heading = re.fullmatch(r"## \[([^\]]+)\]\(\.\./specs/\1/spec\.md\)", line)
                if not heading or heading[1] not in inventory:
                    raise SystemExit(f"{where}: Invalid capability heading")
                capability = heading[1]
            if not line.startswith("|") or line.startswith(("| Scenario | Coverage |", "| --- | --- |")):
                continue
            cells = [cell.strip() for cell in line.strip("|").split("|")]
            if not capability or len(cells) != 4 or not all(cells):
                raise SystemExit(f"{where}: Expected a scenario, coverage, evidence and explanation")
            title, status, evidence, _ = cells
            indexed.append((capability, title))
            if status == "Gap" and evidence == "—":
                continue
            ref = re.fullmatch(r"\[([^\]]+)\]\(\.\./\.\./([^()]+)\) `([^`]+)`", evidence)
            if status not in {"Automated", "Partial"} or not ref:
                raise SystemExit(f"{where}: Invalid coverage or evidence for {title}")
            label, filename, anchor = ref.groups()
            source = (root / filename).resolve()
            if not source.is_relative_to(root) or not source.is_file() or source.name != label:
                raise SystemExit(f"{where}: Invalid evidence path: {filename}")
            if source not in sources:
                sources[source] = source.read_text(encoding="utf-8")
            if anchor not in sources[source]:
                raise SystemExit(f"{where}: Missing evidence anchor in {filename}: {anchor}")
    compare("Scenario", indexed, expected)
    return len(indexed)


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
    scenarios = check_scenarios(Path.cwd(), {cap: scenario_titles(cap) for cap in sorted(actual)})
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
    print(f"Verified {len(actual)} capabilities, {scenarios} scenarios, "
          f"{len(modules)} modules and {len(workflows)} workflows")


if __name__ == "__main__":
    check()
