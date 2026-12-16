# Model routing and token efficiency

Goal: spend the expensive model where thinking matters (planning, hard code, review) and a cheap one where the work is mechanical, without losing quality. A person owns this file; changes go through `/retro` or a PR.

## Tiers

Tasks and agents use tiers, not model names, so a new model only changes this table.

| Tier | Model alias | Effort | Used for |
| --- | --- | --- | --- |
| light | `haiku` | default | mechanical work with a clear pattern |
| standard | `sonnet` | medium | normal feature work (default) |
| heavy | `opus` | high | hard or risky work, planning, review of risky areas |

## How `/spec` sizes a task

Every task in a spec gets a tier, a size and a one-line reason.

| Tier | Typical signs |
| --- | --- |
| light | ≤ ~50 changed lines, 1–2 files; an existing example to copy; config, records/DTOs, renames, docs, simple mapping, straightforward tests |
| standard | ≤ ~300 changed lines; normal business logic with tests; known Spring patterns; one module |
| heavy | concurrency, security or permissions, SQL performance, retrieval or prompt logic, cross-module design, data migrations with existing data, a bug whose cause is unknown, anything the spec marks as high risk |

Rules:
- When in doubt between two tiers, take the higher one.
- Anything that touches permissions, personal data or migrations with data is heavy, whatever its size.
- A task estimated over ~300 lines is split, not made heavy.

## How `/build` uses it

- The `/build` session only orchestrates (standard tier). Each task runs in a fresh subagent of its tier: `builder-light`, `builder-standard`, `builder-heavy`. The orchestrator passes the task text, the spec path and nothing else, so each task starts with a small, clean context.
- Escalation: if a builder reports it is stuck, or the tests are still red after its second attempt, the orchestrator reruns the task one tier higher. Heavy that fails stops and asks the person.
- Never downgrade a task below the tier in the spec.
- Every escalation is written to `docs/learnings.md` (estimated tier, tier that finished it, why). `/retro` uses this to improve the sizing signs above.

## Agents and skills

| Who | Tier | Why |
| --- | --- | --- |
| `/phase`, `/spec`, `/idea` (main session) | heavy | planning is the most important step |
| `architecture-planner`, `risk-planner`, `challenger` | heavy | design trade-offs and risks |
| `product-planner` | standard | scope and users, less deep reasoning |
| `/build` orchestrator | standard | coordinates, does not write code |
| `builder-light` / `-standard` / `-heavy` | per task | see sizing |
| `/review` main session | standard | merges reports, asks the person |
| `correctness-reviewer`, `security-reviewer` | heavy | must catch subtle problems |
| `test-reviewer`, `eval-analyst` | standard | mapping and grouping |
| `/retro` | heavy | changes how all future work is done |

The main session uses whatever model the person started Claude with; start planning sessions with the heavy model (`/model opus`).

## Other ways to save tokens

- One step per session: `/clear` between `/phase`, `/spec`, `/build`, `/review`. Old context is paid for on every turn.
- Keep always-loaded files short (`CLAUDE.md`, `AGENTS.md`). Details live in skills, `.claude/rules/` (loaded only for matching paths) and `docs/process/` (read when a skill says so).
- Subagents for anything that reads a lot (planning advisors, reviewers, builders): only their summary comes back to the main context.
- Use the Java code-intelligence plugin (`jdtls-lsp`) to jump to definitions instead of reading whole files.
- Hooks and test commands print only the tail of the output (the stop hook prints the last 80 lines).
- Deny reading build output and large generated files (`target/`, `*.jar`, logs) in `.claude/settings.json`.
- Specs are the shared memory: a fresh builder reads the spec instead of a long conversation.
- CI review runs with a turn limit (`--max-turns`).
- App side: evals reuse cached model responses for unchanged cases where possible, run nightly instead of on every PR, and can use the provider's batch API (cheaper, not real-time). The LLM judge can run on a cheaper model once its agreement with human labels has been checked.
- Measure: `/retro` looks at escalations and at tokens per topic (Claude Code `/cost` or usage reports) and proposes changes here.
