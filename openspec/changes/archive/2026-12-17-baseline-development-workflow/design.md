# Evidence for contributor and agent workflow

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Requirement ownership, Change closure, Contribution flow, Repository discovery, Agent integration. Keep proposed extensions outside the current contract.

## Decisions

Code review and executed checks answer separate questions. The approved requirements must remain discoverable after a change leaves the active list.

## Evidence

- [AGENTS.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/AGENTS.md)
- [CONTRIBUTING.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/CONTRIBUTING.md)
- [.github/scripts/graphify](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/scripts/graphify)
- [documentation/graphify.md](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/documentation/graphify.md)
- [.github/workflows/claude.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/claude.yml)
- [.github/workflows/claude-code-review.yml](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.github/workflows/claude-code-review.yml)
- [.githooks/pre-commit](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/.githooks/pre-commit)

## Risks / Trade-offs

This import also introduces pinned OpenSpec validation and Copilot setup in the same PR. The project guide, contract checker, Copilot setup and OpenSpec workflow first appear in 3fb8511f0953d3a62499c3e08d3bcf906855acb7. Verify their current revisions on the candidate tree.
