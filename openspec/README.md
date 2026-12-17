# Workeeper requirements

Start with the [coverage index](coverage.md). Each capability owns one set of current requirements
in [specs](specs/). A scenario describes an observable outcome. A scenario alone does not establish
a passing test. Find the [scenario evidence](verification/README.md) for the exact check or gap.
The baseline design records preserve sources and limitations at import time.

## Finding an answer

1. Find the capability in the index or run `openspec list --specs`. Read the full spec with
   `openspec show <id> --type spec`, including platform limits and failure cases.
2. Check [active changes](changes/) separately with `openspec list`. A proposal describes intent.
   Archived changes preserve decisions as of their own revision.
3. Consult [documentation](../documentation/) for derivations, procedures, test commands,
   historical evidence and topics awaiting transfer. Existing links and append-only records remain
   valid. For covered behavior the main spec takes precedence over an older description.
4. Trace disagreements through reachable code and tests. Record a suspected defect separately.
   Escalate unresolved intent before making a discrepancy normative.

## Changing a contract

Use the project skills and OpenSpec 2.4.1 (`npm install -g @fission-ai/openspec@2.4.1`).
Work in the existing checkout for OpenSpec tasks. Follow [AGENTS.md](../AGENTS.md) for gates,
review and delivery. Write repository artifacts in English.

- Explore the current requirement and adjacent callers. Propose a named change with
  `openspec new change <name>`. Follow `openspec status --change <name> --json` and the
  corresponding `openspec instructions <artifact> --change <name> --json` in dependency order.
- Use one delta per affected capability. Keep existing scenarios on modified requirements.
  Put rollout decisions in the design. List implementation and verification work in tasks.
  A purely internal change may use `skip_specs: true` without deltas.
- Obtain maintainer approval before implementation. Apply the tasks, record actual verification
  and obtain independent review. Use `openspec validate <name> --type change --strict` before sync.
- Sync and archive completed changes through the project archive skill. Check the resulting main
  specs and update [coverage](coverage.md) in the same PR. Keep new capabilities indexed and
  remove retired ones from the current inventory. Preserve historical records. Keep module
  and workflow ownership rows in step with settings.gradle.kts and GitHub Actions.
- Update the [evidence table](verification/README.md) when a scenario or its check changes.
  Run `python3 .github/scripts/check_openspec.py` from the repository root. This checks structure,
  inventory and references. Reviewers still compare scenarios with implementation and tests.
  The maintainer merges the PR.

## Reading the initial import

Each `baseline-*` change records behavior present at the source revision shown in its design.
ADDED denotes first inclusion in this catalog. It carries no product rollout. Read the spec first,
then its archived design for provenance and limitations. Assess later changes against current code.
