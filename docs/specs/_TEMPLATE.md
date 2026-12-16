# NNN – <feature name>

Status: draft | approved | done
Mode: lite | full – <one-line reason, criteria in docs/process/planning-playbook.md section 9>
Issue: #<number>
Owner: <name>
Related: docs/spec.md §<section>, ADR <id if any>

## Problem and context

- Who is affected and what they are trying to get done:
- What hurts today / what happens if we do nothing:
- Why now (phase, requirement, risk, feedback):
- Success measure (number or observable behaviour):

## Goal

One or two sentences: what changes for the user, and why.

## Options considered

The main approach. At least three options: the obvious one, the smallest one, a different one.

| Option | Trade-off | Reversible? | Chosen |
| --- | --- | --- | --- |
| A: ... | ... | easy / hard | ✔ |
| B: ... | ... | ... | |
| C: ... | ... | ... | |

Why the chosen option won: ...

## Scope

- In: ...
- Out (explicitly not in this feature): ...

## Assumptions

| Assumption | How we check it | If wrong |
| --- | --- | --- |
| ... | ... | ... |

## Risks (pre-mortem)

It is six months later and this failed. Most likely reasons:

| Risk | Likelihood | Impact | Mitigation or "accepted by <name>" |
| --- | --- | --- | --- |
| ... | low / med / high | ... | ... |

## Acceptance criteria

Each item must be checkable by a command, a test or an eval number. Use Given / When / Then where it helps.

- [ ] AC1: ...
- [ ] AC2: ...
- [ ] `./mvnw -q test` passes (incl. ModularityTest, ArchitectureTest)

## Edge cases

Each one gets a test.

- ...

## Decisions

Every choice a person could reasonably make differently. Asked during `/spec`; new ones found later are added here after the person answers.

| # | Question | Options considered | Chosen | By, date |
| --- | --- | --- | --- | --- |
| D1 | ... | A: ... / B: ... | ... | <name>, YYYY-MM-DD |

## Design notes

- Modules touched: ...
- New cross-module dependency? no / yes → needs an ADR first
- Config keys added: ...
- DB migration: none / V<n>__...

## Tasks

One task = one reviewable commit (aim for under ~300 changed lines). The build stays green after every task.
`/build` runs each task in a fresh builder of its tier (`docs/process/model-routing.md`), commits it and ticks its box, without check-ins. It stops only for a decision that is not in the table above.

### T1 – <goal>
- [ ] done
- Tier: light | standard | heavy – <one-line reason> · Size: ~<n> lines, <n> files
- Files: `src/main/java/...`, `src/test/java/...`
- Test types: unit, slice, integration, ... (minimum per `docs/process/testing-strategy.md`)
- Tests first: ...
- Covers: AC1, edge case "..."
- Depends on: –

### T2 – <goal>
- [ ] done
- Tier: ... · Size: ...
- Files: ...
- Test types: ...
- Tests first: ...
- Covers: ...
- Depends on: T1

### Tn – Documentation
- [ ] done
- Tier: light – docs only · Size: small
- Files: whichever apply: `README.md` (setup, run, config), `docs/runbooks/` (operations, alerts, recovery), `docs/user/` (Croatian user guide: what the assistant can and cannot answer), `docs/spec.md` (if a requirement changed), ADR status, `.env.example` (new config keys)
- Test types: none; the reviewer checks it
- Covers: definition of done "docs updated"
- Depends on: all other tasks

Coverage: AC1 → T1 · AC2 → T2 · ...

## Quality impact

- Affects retrieval, prompts, chunking or model config? no / yes → run `/eval`, before/after table in the PR
- Expected effect on metrics: ...

## Rollout and operations

- Feature flag / migration order / backwards compatibility: ...
- Monitoring and alerts: ...
- Rollback: ...
- Runbook or support notes: ...

## Open questions

Must be empty before `Status: approved`.

- none
