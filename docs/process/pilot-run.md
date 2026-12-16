# Pilot run: test the workflow on phase 1

The workflow has not run on a real project yet. Until it has, every rule in it is a guess. The pilot runs phase 1 through the full workflow once, watches what actually happens, and turns that into changes with `/retro`. Plan about two weeks at the normal pace.

## Before you start

1. Empty GitHub repo; unpack this package at its root; commit and push to `main` yourself (the only direct push).
2. Branch protection on `main`: PRs only, required checks `CI` and `Process checks`, no force push. Required approvals: 0 if you work alone (GitHub does not let you approve your own PR); 1 once a second person joins.
3. Labels: `idea`, `topic`, `spec-ready`, `run-evals`, `process-override`. GitHub Project board with auto-add and "PR merged → Done".
4. `gh auth login`; Claude Code installed; `/install-github-app` for the PR review workflow; `ANTHROPIC_API_KEY` secret.
5. Start a notebook file outside the repo (or a doc) for observations during the pilot.

## Run

| Step | Do | Watch for (write it down) |
| --- | --- | --- |
| 1 | `/model opus`, then `/phase 1` | Do the advisors find real issues? Are the questions useful or noise? How many rounds until "nothing open"? Are the topics a sensible size? |
| 2 | Wave 1 topic: `claude -w …`, `/spec <issue>` | Does it propose the right mode (lite/full)? Do the tasks name real files? Did it miss a decision you only notice later? |
| 3 | `/clear`, `/build docs/specs/…` | Does it stop only for real decisions? Do builders get stuck? Which tier escalated? Does the stop hook fire correctly? Does the spec hook block code before approval? |
| 4 | `/clear`, `/review docs/specs/…` | Are the findings real? Duplicates between reviewers? Anything you found yourself that the reviewers missed? |
| 5 | Open the PR, let CI run | Do `CI` and `Process checks` pass for honest reasons? Any false alarm? |
| 6 | Merge | Did the issue close and the board update? |
| 7 | Repeat 2–6 for the other topics (parallel in a second worktree for one wave) | Merge conflicts between topics? Migration numbering clashes? |
| 8 | `/retro phase 1` | Does it use the metrics? Are the proposed changes small and grounded? |

## Measure

- Time you spent per step (rough, in minutes) and how often you had to step in.
- Cost per topic (the `Cost:` line in each review record).
- `python3 scripts/metrics.py` after each merged topic.

## Decide after the pilot (with `/retro`)

- Keep, change or drop each part: advisors, lite mode criteria, three reviewers, tier sizing, process checks.
- Anything that cost more time than it saved goes, unless it caught a real problem.
- Write the outcome as an ADR ("Workflow after pilot") so later changes have a baseline.
