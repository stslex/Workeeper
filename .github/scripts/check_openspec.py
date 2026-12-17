"""Check the live OpenSpec inventory and completion of archived changes."""

import json
from pathlib import Path
import re
import subprocess


def openspec(*args):
    result = subprocess.run(["openspec", *args, "--json"], check=True, stdout=subprocess.PIPE)
    return json.loads(result.stdout)


def check():
    root = Path.cwd()
    report = openspec("doctor")
    if not report["root"]["healthy"] or Path(report["root"]["path"]).resolve() != root:
        raise SystemExit(report)
    for scope in ("--all", "--archived"):
        subprocess.run(["openspec", "validate", scope, "--strict", "--no-interactive"], check=True)

    index = Path("openspec/coverage.md").read_text(encoding="utf-8")
    indexed = re.findall(r"\]\(specs/([^()\s]+)/spec\.md\)", index)
    actual = {item["id"] for item in openspec("list", "--specs")["specs"]}
    if not actual or len(indexed) != len(set(indexed)) or actual != set(indexed):
        raise SystemExit(f"Empty or inconsistent inventory. Indexed {indexed}, found {sorted(actual)}")
    for link in re.findall(r"\]\(([^)#]+)\)", index):
        if not (Path("openspec") / link).exists():
            raise SystemExit(f"Broken coverage link: {link}")
    print(f"Verified {len(actual)} indexed capabilities")


if __name__ == "__main__":
    check()
