---
name: spec
description: Plan one topic in depth - broad analysis with four planning advisors, many options and questions, then a detailed spec with every decision answered by me and small ordered tasks. No code.
disable-model-invocation: true
arguments: issue
---
Plan the topic: $issue
(`$issue` is a GitHub issue number, or a one-line idea if there is no issue yet.)

Planning step, and the most important one. Follow `docs/process/planning-playbook.md` in full. Be broad before you are detailed, bring many options, ask many questions. Take the time it needs. Do not write code here.

## A. Set up

0. Spec number = the GitHub issue number, zero-padded to 3 digits (issue 42 → `042`), so topics planned in parallel never clash. If there is no issue yet, ask me whether to open one first.
   Create the topic branch from the latest `origin/main` (works in a worktree too): `git fetch origin && git switch -c feat/<spec number>-<kebab-name> origin/main`. Everything for this topic is committed here.
1. Read: the issue (`gh issue view $issue --comments`), `docs/process/planning-playbook.md`, `docs/process/testing-strategy.md`, `docs/process/model-routing.md`, open entries in `docs/learnings.md`, `docs/spec.md`, `AGENTS.md`, the phase plan in `docs/phases/` this issue belongs to, `docs/specs/`, `docs/adr/`, and the code in the modules this will touch. Load `java25-spring-boot` (or `python-secure-modern`).

## B. Widen the view

2. Decide the proposed mode (playbook section 9; the phase plan may already propose one). Full: start the four planning advisors in parallel, in one message: `product-planner`, `architecture-planner`, `risk-planner`, `challenger`. Lite: start only `challenger`. Give each the issue number, the spec draft path if any, and the files you read. Do not give them your own preferred solution.
3. While they work, draft the problem statement yourself (playbook section 1).
4. Merge their reports into one picture:
   - the problem, users, success measure and why now
   - every real decision, each with at least three options (obvious / smallest / different) and a recommendation
   - the questions only I can answer
   - the pre-mortem, risks and assumptions
   Keep points the advisors disagree on as open decisions; do not resolve them yourself.
5. Show me a short big-picture summary (at most 15 lines): what the topic really is, the main options, the challenger's strongest objection, and the top risks.

## C. Ask, in rounds

6. Ask with AskUserQuestion, up to 4 questions per round, 2–4 options each, your recommendation first with the reason in the option description:
   - Round 1, framing: the mode (lite or full, with the reason; I confirm it), goal, users, success measure, scope, constraints. Include the challenger's "do we need this / is there a simpler way" if it is serious.
   - Round 2, approach: the main design options.
   - Round 3 and later: details from the playbook checklist (UX, data, security, failure, scale, AI quality, cost, observability, rollout, operations, dependencies).
   In lite mode, at most two rounds: framing with approach, then details. After each round, say which areas are still open. Keep going until nothing is open or I say "enough"; then record which defaults were taken because I said so.
7. If an unknown blocks a decision, propose a time-boxed spike task instead of guessing, and ask me.

## D. Write the spec

8. Create `docs/specs/<spec number>-<kebab-name>.md` from `docs/specs/_TEMPLATE.md`. Set `Issue: #<number>`, `Status: draft` and `Mode:` with the reason. Fill every section:
   - Problem and context, success measure.
   - Options considered: for the main approach, all options with trade-offs and why the chosen one won.
   - Decisions table: every answer, options considered, who decided.
   - Assumptions (with how each is checked), risks from the pre-mortem (mitigation or accepted by me), rollout and operations.
   - Acceptance criteria: checkable by a command, a test or an eval number; Given / When / Then where it helps.
   - Edge cases: each will get a test and belongs to a task.
   - Tasks: one reviewable commit each (aim under ~300 changed lines), ordered so the build stays green after every task (migration → domain → module logic with tests → wiring → API → docs). Spike tasks first if any. The last task is always `Documentation` (light tier, from the template): README, runbooks, the Croatian user guide, `docs/spec.md`, ADR status and `.env.example`, whichever the change affects; name the files. Each task: goal, files or classes (real paths), tier and size with a one-line reason (rubric in `docs/process/model-routing.md`), test types (at least the minimum in `docs/process/testing-strategy.md`), tests to write first, ACs and edge cases covered, depends on. Coverage line at the end. If the topic introduces a new test layer from the rollout plan in the testing strategy, it gets its own task.
   - Open questions: must be empty before approval.
9. If a decision is architectural (module boundaries, data model, provider, public API), draft an ADR in `docs/adr/` with all options considered and my answer.
10. Quality bar (playbook section 9): check every item and fix gaps before showing me. Name any checklist area you skipped and why.
11. Commit the draft without asking: `<spec number> spec: <name> (draft)`, with each decision in the body as `D<n>: <question> -> <answer> (decided by <git user.name>)`.

## E. Approve

12. Show me the summary (goal, options chosen, decisions, tasks with their tiers, top risks, assumptions to check) and the file path. Ask me (AskUserQuestion): approve / I will edit the file first / change something / ask me more. If I edit, wait, re-read and recheck the quality bar. If I want more questions, go back to step 6.
13. On approval: set `Status: approved` and commit `<spec number> spec: approved by <git user.name>`.
14. If there is an issue: comment with the spec path, branch and task list (`gh issue comment`), and add the label `spec-ready`.
15. End with the next step: `/build docs/specs/<file>` in a fresh session (`/clear`).
