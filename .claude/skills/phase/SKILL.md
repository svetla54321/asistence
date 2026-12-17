---
name: phase
description: Plan a delivery phase in depth - whole-project view with four planning advisors, options and many questions, then topics in parallel waves; open a GitHub milestone and issues after my approval. No specs, no code.
disable-model-invocation: true
arguments: phase
---
Plan delivery phase $phase from `docs/spec.md` (section "Faze isporuke").

Planning step, above `/spec`: phase (milestone) → topics (issue + spec + branch each) → tasks (inside the spec). Follow `docs/process/planning-playbook.md` in full. Look at the whole project, bring options including unusual ones, ask many questions. I decide. Do not write specs or code here.

## A. Understand

1. Read: the playbook; `docs/process/testing-strategy.md` (its rollout plan says which test layers this phase introduces); open entries in `docs/learnings.md`; for phase 5 also `docs/process/deployment.md` and ADR 0004; the whole of `docs/spec.md` (not only this phase: requirements, NFRs, architecture, risks, open questions, all phases); `AGENTS.md`; `docs/adr/`, `docs/phases/`, `docs/specs/`; milestones and issues (`gh api repos/{owner}/{repo}/milestones`, `gh issue list --state all --limit 100`); the current state of the repo.
2. Write down for yourself: the phase goal, its "Završeno kad" (done when) line, what earlier phases left behind, and what later phases will need from this one.

## B. Widen the view

3. Start the four planning advisors in parallel, in one message: `product-planner`, `architecture-planner`, `risk-planner`, `challenger`. Give each the phase number and the paths above. Do not give them your own split into topics.
4. Merge their reports: phase-level decisions with at least three options each, questions only I can answer, the phase pre-mortem, risks, assumptions, and anything the phase in `docs/spec.md` is missing or gets wrong. Keep disagreements as open decisions.
5. Show me a big-picture summary (at most 15 lines): what this phase really has to achieve, what is missing from its definition, the challenger's strongest objection, and the top risks.

## C. Ask, in rounds

6. Ask with AskUserQuestion, up to 4 per round, 2–4 options each, recommendation first:
   - Round 1, framing: phase goal and done-when (is it right, is it measurable), scope, constraints (time per week, budget, hardware such as a GPU for a local model).
   - Round 2, approach: phase-level choices (e.g. tools, providers, order of work) and open questions from `docs/spec.md` that block this phase.
   - Round 3 and later: the playbook checklist at phase level.
   After each round, say what is still open. Continue until nothing is open or I say "enough". Decisions that belong to one topic can wait for its `/spec`: say which.

## D. Split into topics

7. Propose 3–6 topics. A topic is one feature reviewable in one PR (about 1–4 days). Where it helps, offer me two different ways to split the phase (for example by layer vs. thin end-to-end slices) and recommend one. For each topic:
   - title and outcome in one sentence
   - proposed mode, lite or full, with the reason (playbook section 9)
   - phase items, requirements (F1–F11, NFRs), test layers from the testing strategy rollout, and done-when parts it covers
   - depends on (other topics); spikes needed first
   - files it likely shares with other topics: `pom.xml`, Flyway migrations, `application.yml`, `docker-compose.yml`, shared interfaces
8. Order topics into waves. Topics in one wave run in parallel on separate branches, so they must not depend on each other and should not both add a Flyway migration or change the same shared file. Base setup (build, module skeleton) goes alone in wave 1.
9. Coverage check: every phase item and every part of the done-when line belongs to a topic; name the topic that proves the done-when line. Show me the plan (waves → topics, coverage, dependencies, risks) and ask me to approve or change it (AskUserQuestion). Repeat until I approve.

## E. Record and open

10. Write `docs/phases/phase-$phase.md`: goal, done-when, big-picture summary, decisions with options considered and my answers (decided by `<git user.name>`), pre-mortem and risks, assumptions, waves, topics. Commit on a branch from the latest main (`git fetch origin && git switch -c plan/phase-$phase origin/main`): `phase $phase: plan approved by <git user.name>`.
11. Create the GitHub objects (each command asks me for permission):
    - milestone `Faza $phase – <name>`, description = the done-when line: `gh api repos/{owner}/{repo}/milestones -f title=... -f description=...`
    - one issue per topic: `gh issue create --milestone ... --label topic`; body: outcome, covered items and requirements, `Depends on #N`, wave, shared files, risks and decisions that the topic's `/spec` must still settle, "Spec: run /spec <this issue number>"
    - fill the issue numbers into `docs/phases/phase-$phase.md` and commit.
12. Push `plan/phase-$phase` and open a docs-only PR for the plan without asking, then give me the link (I merge it).
13. End with how to start wave 1: for each topic, a separate terminal with `claude -w <issue number>-<kebab-name>`, then `/spec <issue number>` there.
