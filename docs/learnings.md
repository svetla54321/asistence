# Learnings

Append-only log of things learned while planning, building, reviewing or running evals. Any step may add an entry without asking; nothing here changes a rule by itself. `/retro` turns entries into proposed changes, and a person decides.

Add an entry when you notice:
- a mistake that a rule, a checklist item or a test would have prevented
- a decision that `/spec` should have found but the build or review had to ask
- a task whose tier or size was wrong (escalation, split, much smaller than planned)
- a pattern or command that worked well and should become the default
- a trap: a tool, library or environment behaviour that cost time
- a slow, flaky or noisy test or gate

Format (newest at the bottom):

```
### L<n> – <short title>
- Date / step / scope: YYYY-MM-DD / plan | build | review | eval | ci / spec or phase
- What happened:
- Evidence: commit, file:line, review finding, CI run
- Suggested change: file + what to change
- Status: open | applied (<file>, retro <date>) | rejected (<reason>)
```

<!-- entries start below -->

### L1 – Risk advisor misread repo protection
- Date / step / scope: 2026-12-16 / plan / phase 1
- What happened: `risk-planner` reported `main` as unprotected and the Claude review as failing on every PR. It only checked the classic branch protection endpoint (404), while the repo uses a ruleset, and it did not see that both Claude workflows were disabled by hand. One question to the person was asked on that wrong premise and had to be asked again.
- Evidence: `gh api repos/{owner}/{repo}/rulesets` shows ruleset `main` active; `gh workflow list --all` shows both Claude workflows `disabled_manually`; docs/phases/phase-1.md P12
- Suggested change: `.claude/agents/risk-planner.md`: check rulesets (`/rules/branches/main`) and workflow state (`gh workflow list --all`) before reporting protection or CI findings; `/phase` step A: read the pilot notebook / setup notes when they exist
- Status: open

### L2 – Answer needing a rule change was rejected one question later
- Date / step / scope: 2026-12-16 / plan / phase 1
- What happened: the person chose a real package name, then did not approve the AGENTS.md change that the name required, so the name stayed `com.example.assistant` after a third question. The first question did not say that a new name means a rule-file change through /retro.
- Evidence: docs/phases/phase-1.md P13
- Suggested change: `.claude/skills/phase/SKILL.md` and `spec/SKILL.md`: when an option needs a change to AGENTS.md, rules or skills, say so in the option description
- Status: open

### L3 – git autocrlf and missing python3 on the Windows dev machine
- Date / step / scope: 2026-12-16 / plan / phase 1
- What happened: `core.autocrlf=true` converts files to CRLF in the working copy ("LF will be replaced by CRLF"), which is the trap for `mvnw` the advisors predicted. `python3` resolves to the Microsoft Store alias, so `scripts/check-setup.py` cannot run locally; it only runs in CI.
- Evidence: commit 669d929 output; `python3 scripts/check-setup.py`
- Suggested change: topic #2 adds `.gitattributes` rules (`* text=auto eol=lf`, `mvnw` with exec bit); README quickstart and `docs/process/pilot-run.md` "Before you start" mention Python 3 (`py -3` on Windows)
- Status: open
