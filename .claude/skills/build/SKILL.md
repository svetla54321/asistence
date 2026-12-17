---
name: build
description: Implement an approved spec end to end without check-ins. Orchestrates one fresh builder subagent per task on the tier the spec chose, escalates when stuck, records the small decisions builders make, and stops only for a high-impact decision.
disable-model-invocation: true
arguments: spec task
model: sonnet
---
Implement `$spec` (a file in `docs/specs/`). Start at task `$task` if given, otherwise at the first unchecked task.

Implementation step. You are the orchestrator: you do not write the code yourself. Each task runs in a fresh builder subagent on the tier the spec gave it (see `docs/process/model-routing.md`). Work through all tasks without asking me for approval. The only reasons to stop and ask are a high-impact decision (see "Decisions: who decides" in AGENTS.md) and a heavy builder that is stuck. Review is a separate step: do not open a PR.

Before the first task:
1. Read the spec. If `Status` is not `approved`, stop and tell me.
2. Switch to the spec's branch `feat/<spec number>-<kebab-name>` (created by `/spec`). Never work on `main`.

For each task, in order:
1. Read the task's `Tier` (light / standard / heavy). If it is missing, use standard and write a learning about it.
2. Start the matching subagent (`builder-light`, `builder-standard` or `builder-heavy`) with only: the spec path, the task id, the branch name. Wait for its report.
3. Act on the report:
   - **done**: check that the commit exists and the task box is ticked. If the report lists decisions the builder made, add each to the spec's Decisions table as "decided by Claude during /build" with its one-line reason and commit it (`<spec number> T<n>: decisions recorded`). Go to the next task.
   - **stuck** or tests still red: rerun the same task one tier higher (light → standard → heavy). Write a learning to `docs/learnings.md` titled `Escalation T<n> <from tier> to <to tier>` with the spec number in its scope line (estimated tier, tier that finished it, why) and commit it. If heavy is stuck, stop and ask me, with what was tried.
   - **needs decision**: check that it really is high-impact under AGENTS.md. If not, decide it yourself, record it as above, and rerun the task on the same tier. If it is, ask me (AskUserQuestion, 2–4 options, recommendation first). Add my answer to the spec's Decisions table, commit it (`<spec number> decision D<n>: <answer> (decided by <git user.name>)`), then rerun the task on the same tier.
4. Never run two builders at the same time on one branch; tasks inside a topic run in order.

After the last task:
1. Run the full check yourself: `./mvnw -q spotless:apply test` and `./mvnw -q verify -DskipUnitTests`. If red, give the failing task to the builder of its tier once more.
2. If the spec says quality impact = yes, ask me before running `/eval` (it costs money).
3. Print one short report: each AC → the test or command that proves it; tier planned vs. tier used per task; decisions taken during the build (mine and Claude's, so I can overrule any in the PR); learnings written.
4. End with the next step: `/review docs/specs/<file>` in a fresh session (`/clear`). Do not push.
