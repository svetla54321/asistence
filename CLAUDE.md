@AGENTS.md

## Claude Code specifics

The person decides in planning and approves the release. Development (build, review fixes) runs on its own: Claude makes and records the small decisions and asks only about high-impact ones (see "Decisions: who decides" in AGENTS.md).

0. `/phase <n>` – planning: split a delivery phase from `docs/spec.md` into topics in parallel waves; after approval open a milestone and one issue per topic.
1. `/idea [topic]` – planning (for work outside a phase): propose candidates from the repo and issues; the person picks; open a GitHub issue.
2. `/spec <issue>` – planning: ask the person every decision up front, write the spec with small ordered tasks. The person sets `Status: approved`.
3. `/build <spec>` – implementation: orchestrates one fresh builder per task on its tier (light / standard / heavy), escalates when stuck, everything committed. Stop only for a high-impact decision.
4. `/review <spec>` – release, in a fresh session: three reviewer subagents (correctness, security, tests) review the branch in parallel; Claude decides what to fix and records why, then opens the PR itself unless a high-impact question or an eval is open.
5. `/retro [spec | phase n]` – after a topic is merged and at the end of every phase: turn `docs/learnings.md`, review findings and escalations into proposed improvements to skills, rules and process docs; the person approves each.

- Each topic is `Mode: lite` or `full` (playbook section 9); lite uses only the challenger in planning and one reviewer in release.
- Planning skills follow `docs/process/planning-playbook.md` and consult the four planning advisors (`product-planner`, `architecture-planner`, `risk-planner`, `challenger`) in parallel before asking the person.
- One topic = one issue = one spec = one branch = one worktree. Independent topics run in parallel; tasks inside a topic run in order.
- Ask decisions with the AskUserQuestion tool when it is available: 2–4 options, recommended one first. Outside planning, ask only high-impact decisions.
- Load `java25-spring-boot` before writing or reviewing Java, `python-secure-modern` before Python, `thymeleaf-htmx` + `ui-design` before anything in templates or static assets, `postgres-project` (with `supabase-postgres-best-practices`) before SQL, migrations or repositories.
- Never merge, and never push to `main`.
- Write to `docs/learnings.md` whenever something is worth remembering; never change skills, agents, rules or process docs outside `/retro`.
- Tests: `docs/process/testing-strategy.md`. Models and tokens: `docs/process/model-routing.md`.
- For eval failures, use the `eval-analyst` subagent to group failures before changing code.
- `/eval` runs the paid eval suite. Running it costs money, so ask first.
