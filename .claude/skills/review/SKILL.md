---
name: review
description: Release step. Independent review of a finished feature branch against its spec by reviewers in separate contexts; Claude decides and records what to fix, asks only about high-impact decisions, and opens the PR itself when nothing is open.
disable-model-invocation: true
arguments: spec
---
Review the current branch against `$spec`.

Release step. Run this in a fresh session, not in the one that built the code.

1. Check the basics and report them first:
   - current branch is not `main`; `git status` is clean
   - rebase onto the latest main, because other topics may have merged meanwhile: `git fetch origin && git rebase origin/main`. Resolve purely mechanical conflicts yourself. If both topics added a Flyway migration with the same version, renumber this branch's migration (it is not applied anywhere yet). If two topics changed the same behaviour, stop and ask me.
   - all tasks in the spec are checked
   - `./mvnw -q test` passes (show the last lines of output)
2. Read `Mode:` in the spec. Full: start the three reviewers in parallel, in one message: `correctness-reviewer`, `security-reviewer`, `test-reviewer`. Lite: start only `correctness-reviewer` and tell it the topic is lite, so it also does the test checks. If the diff touches security config, SQL, migrations, retrieval, prompts or tools (`git diff --name-only origin/main...HEAD`), use the full review whatever the mode, and say why. Give each only the spec path and the base branch (`main`). Do not give them any opinion of the code or summary of how it was built.
3. Wait for all three. Merge their findings into one list grouped blocking / should fix / note, number them R1, R2, ..., and mark which reviewer found each. Merge duplicates and keep the higher severity. Do not drop, soften or argue with any finding, and do not fix anything yet.
4. Decide yourself which findings to fix (AGENTS.md "Decisions: who decides"). Don't ask me about each one.
   - Blocking and should fix: fix it. Exceptions: the fix needs a high-impact decision (collect those and ask me in one AskUserQuestion round, recommendation first), or it contradicts the spec's Decisions table or an ADR (then reject it and name the decision). Never reject a blocking finding without asking me.
   - Note: fix it if it is small and inside the spec's scope; otherwise reject it with a one-line reason (for example "belongs to topic D").
5. Record the decisions in `docs/reviews/<spec number>-<kebab-name>.md`: each finding with its group, the decision (fix / reject), a one-line reason for each rejection, and who decided (Claude, or me where I was asked). For the `Cost:` line, write the amount if my usage shows one for this topic, otherwise "unknown". Don't ask me for it. Commit it without asking: `<spec number> review: decisions`.
6. Fix them one commit each (`<spec number> review: fix <what>`), and run the tests. If a fix turns out to need a high-impact decision, ask me then and add the answer to the review file and the spec's Decisions table.
7. If anything was fixed, run only the reviewers whose findings were fixed once more, on the new commits. Handle new findings from that pass the same way (steps 4–6) and add them to the review file. Repeat until a pass has no blocking or should-fix findings.
8. If the spec says quality impact = yes and there is no eval result yet, evals are needed: they cost money, so ask "run `/eval` now, or add the `run-evals` label to the PR" in step 10.
9. For every finding that a rule, a checklist item, a test layer or better planning would have prevented, append an entry to `docs/learnings.md` and commit it.
10. Draft the PR: title `<spec number> <feature name>`; body with the goal, the AC → proof table, decisions taken during the build, eval before/after if any, a link to `docs/reviews/<file>`, and `Closes #<issue from the spec>`. If a high-impact question or the eval question from step 8 is open, show the draft and ask those in one AskUserQuestion round. Otherwise do not ask: go straight to step 11.
11. Push and open the PR (after my answer if step 10 asked, otherwise on your own): `git push -u origin HEAD` (use `--force-with-lease` only if the branch was pushed before and has been rebased since, and say so) and `gh pr create --title ... --body ...`. Then report the PR link and a short list of the decisions you made in this review, so I can overrule any in the PR. CI and the automated PR review then run. Merging is mine; never merge.
