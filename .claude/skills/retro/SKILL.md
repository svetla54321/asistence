---
name: retro
description: Self-improvement step. Turn what was learned while building a topic or phase into concrete, approved improvements to skills, agents, rules, playbooks, testing strategy and model routing.
disable-model-invocation: true
arguments: scope
---
Run a retrospective for: $scope
(`$scope` is a spec file, a phase number such as `phase 2`, or empty for all open learnings.)

This is how the workflow learns. You propose changes to how all future work is done; I decide every one of them. Run it after a topic is merged, and always at the end of a phase.

0. Run `python3 scripts/metrics.py` (per-topic numbers: late decisions, escalations, review findings, review fixes, days, cost, compared for lite and full topics) and `python3 scripts/check-setup.py` (drift between setup files). Use both as evidence below.
1. Gather evidence, read-only:
   - open entries in `docs/learnings.md` (for the scope)
   - review files in `docs/reviews/` and the findings that were fixed: each one is a sign that planning, a rule or a skill missed something
   - specs in scope: decisions asked during the build (should `/spec` have found them?), tier planned vs. used, tasks split or added late, open questions that came up late
   - CI and eval history if available: flaky tests, slow gates, metrics close to thresholds
   - git log for the scope: reverts, fix-up commits, repeated changes to the same files
2. Group the evidence into patterns. Count how often each happened. Ignore one-offs unless the cost was high.
3. For each pattern, propose a concrete change with a diff-sized description: which file (skills, agents, `.claude/rules/`, `AGENTS.md`, `CLAUDE.md`, `docs/process/planning-playbook.md`, `docs/process/testing-strategy.md`, `docs/process/model-routing.md`, spec or review templates), what exactly changes, and what evidence supports it. Give options where there is a real choice (e.g. a new rule vs. a new checklist item vs. a new test). Prefer the smallest change that would have prevented the problem. Also propose removing rules that did not help or slow work down.
4. Also check earlier retros: did changes applied last time stop the problem? Say which worked and which did not.
5. Ask me about each proposal (AskUserQuestion, up to 4 per round): apply / change it / reject. Never apply a change I did not approve.
6. Apply the approved changes on a branch from the latest main (`git fetch origin && git switch -c retro/<scope-kebab> origin/main`). Each edit to a skill, agent, rule or process file asks me for permission; that is intended.
7. Update `docs/learnings.md`: set each used entry to `applied` (with the file changed) or `rejected` (with my reason). Commit: `retro <scope>: <n> changes approved by <git user.name>`.
8. At the end of a phase only: write a one-page `docs/phases/phase-<n>-review-pack.md` for an outside reviewer (a colleague or mentor, since I am the only approver): what was built, the five most important decisions with the options considered, the metrics table, open risks, and three questions I want a second opinion on. Commit it with the retro changes and remind me to send it to someone.
9. Push and open the PR without asking, then give me the link (I merge it). Changes to hooks and `.claude/settings.json` are never made here: list them for me to make by hand.
