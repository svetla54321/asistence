# Planning playbook

Planning (`/phase`, `/idea`, `/spec`) is the most important part of the workflow. A mistake found here costs a question; the same mistake found after the build costs a rewrite. So planning is broad, slow and thorough on purpose. Build and review can be fast because planning was not.

Every planning skill follows this playbook. The person decides; Claude widens the view, brings options and asks.

## 1. Start from the problem, not the solution

Before any design, write down and confirm with the person:

- Who is affected (which users, admins, support, other teams) and what they are trying to get done.
- What hurts today, and what happens if we do nothing.
- How we will know it worked: a number or an observable behaviour (eval metric, latency, rating, support tickets).
- Why now: which phase, requirement, risk or feedback this comes from.

If any of these is unclear, that is the first question to ask.

## 2. Look at the whole picture

Check the change against everything around it, not only the code it touches:

- `docs/spec.md`: functional and non-functional requirements, architecture, risks, open questions.
- Earlier and later phases: does this make a later phase easier or harder? Do not paint the project into a corner.
- ADRs and module boundaries: does this fit, or does it need a new decision?
- Data: what is stored, for how long, who can read it, what happens to existing data.
- Operations: how it is deployed, monitored, rolled back, and who gets woken up when it breaks.
- Cost: model tokens, infrastructure, and the person's time to maintain it.
- People and process: who else is affected, who must approve, what must be communicated.

## 3. Always bring options, including unusual ones

For every real decision, bring at least three options:

1. **The obvious one**: what most teams would do.
2. **The smallest one**: do less, do it later, or do nothing. Often the right answer.
3. **The different one**: reuse something that exists (library, service, platform feature), change the process instead of the code, or approach the problem from another side. Think outside the usual frame here.

Compare options on: value for users, effort, risk, reversibility, running cost, security and privacy, and what it does to later phases. Give a recommendation and say why, but the person chooses.

Reversibility matters most. A choice that is cheap to undo (a config value, an internal class) can be made quickly. A choice that is expensive to undo (data model, public API, provider, anything users get used to) gets more options, more questions and usually an ADR.

## 4. Ask a lot, in rounds

Asking is cheap; guessing is expensive. Ask in rounds, broad first and then deep, with up to 4 questions per round (AskUserQuestion), each with 2–4 options and a recommendation first:

- **Round 1, framing**: goal, users, success measure, scope, constraints (time, money, people, rules).
- **Round 2, approach**: the main options from section 3.
- **Round 3 and later, details**: the checklist below, edge cases, rollout.

Keep going until no question is open. If the person says "enough" or "you decide", record that as their decision and which default was taken. Never fill a gap silently.

Question checklist (skip what clearly does not apply, but say you skipped it):

- **Users and UX**: who sees what; error messages; empty states; Croatian and English; accessibility.
- **Data**: model, migrations, retention, deletion, backfill of existing data.
- **Security and privacy**: permissions, personal data, GDPR, EU region, secrets, abuse and prompt injection.
- **Failure**: what happens when a model, the database or an internal service is slow, down or wrong.
- **Scale and performance**: expected load, latency targets, limits.
- **AI quality**: which eval cases prove it works; what counts as a wrong answer; fallback model.
- **Cost**: per request, per day, limits and alerts.
- **Observability**: logs, metrics, traces, dashboards, alerts.
- **Rollout**: feature flag, migration order, backwards compatibility, rollback.
- **Operations**: runbook, who owns it, support process.
- **Dependencies**: other teams, external services, licences, approvals.

## 5. Pre-mortem

Imagine it is six months later and this feature failed or caused an incident. Write the three to five most likely reasons and turn each into a mitigation, a test, an eval case, or an explicit accepted risk the person signs off.

## 6. Assumptions and unknowns

List every assumption ("documents are mostly text PDFs", "50 users at once"). For each: how we will check it and what changes if it is wrong. If an unknown blocks the design, plan a time-boxed spike task first (a throwaway experiment with a question and a time limit) instead of guessing.

## 7. Slice small, end to end

Prefer a thin vertical slice that works end to end over a complete layer that does nothing on its own (walking skeleton). Every topic should be independently reviewable and mergeable. Write down what is explicitly out of scope and why.

## 8. Write it so the build cannot misread it

- Acceptance criteria are checkable: Given / When / Then, a command, a test, or an eval number.
- Every decision is in the Decisions table with the options considered and who decided.
- Tasks are small (one commit each), ordered, with tests named first.
- No TBD, no "should be fast", no open question left when the spec is approved.

## 9. Depth: lite or full

Not every topic needs the full treatment. Planning depth is chosen per topic and recorded in the spec header (`Mode: lite | full`).

A topic may be **lite** only if all of these hold:
- small: at most ~2 days of work and at most 4 tasks;
- no permissions, personal data, authentication or other security-relevant change;
- no data model change, no migration that touches existing data, no public API change;
- no new dependency, library, provider or model;
- no change to retrieval, prompts or model settings (anything that needs an eval);
- easy to reverse.

Everything else is **full**. When in doubt, full.

| Step | Full | Lite |
| --- | --- | --- |
| Planning advisors | all four in parallel | `challenger` only |
| Question rounds | until nothing is open | at most 2 rounds (framing + approach, then details); the checklist is still walked, briefly |
| Options per decision | at least three | at least two (one of them "smaller / not now") |
| Pre-mortem | full | three likely failure reasons in one table |
| Review | three reviewers in parallel | `correctness-reviewer`, which also does the test checks; escalates to full review automatically if the diff touches security, SQL, migrations, retrieval, prompts or tools |

`/phase` proposes a mode per topic; `/spec` proposes it again with the reason and the person confirms it in the first question round. A lite topic that turns out bigger switches to full (a decision: ask). `/retro` compares outcomes of lite and full topics (review findings, rework, escalations) and proposes changes to these criteria.

## 10. Quality bar before approval

A plan is ready only when:

- the problem, users and success measure are written and confirmed;
- every real decision has at least three options considered and the person's answer;
- the pre-mortem is done and each risk has a mitigation or is accepted;
- assumptions are listed with how they will be checked;
- the checklist in section 4 was walked, and skipped areas are named;
- scope "In" and "Out" are explicit;
- the planning advisors for the topic's mode (four for full, the challenger for lite) were consulted and their points are either used or answered.
