---
name: review
description: Release step. Independent review of a finished feature branch against its spec by a reviewer in a separate context; I decide what to fix; PR only after my OK.
disable-model-invocation: true
arguments: spec
---
Review the current branch against `$spec`.

Release step. Run this in a fresh session, not in the one that built the code.

1. Check the basics and report them first:
   - current branch is not `main`; `git status` is clean
   - rebase onto the latest main, because other topics may have merged meanwhile: `git fetch origin && git rebase origin/main`. Resolve purely mechanical conflicts yourself. If a conflict needs a choice (two topics changed the same behaviour, or both added a Flyway migration with the same version), stop and ask me.
   - all tasks in the spec are checked
   - `./mvnw -q test` passes (show the last lines of output)
2. Read `Mode:` in the spec. Full: start the three reviewers in parallel, in one message: `correctness-reviewer`, `security-reviewer`, `test-reviewer`. Lite: start only `correctness-reviewer` and tell it the topic is lite, so it also does the test checks. If the diff touches security config, SQL, migrations, retrieval, prompts or tools (`git diff --name-only origin/main...HEAD`), use the full review whatever the mode, and say why. Give each only the spec path and the base branch (`main`). Do not give them any opinion of the code or summary of how it was built.
3. Wait for all three. Merge their findings into one list grouped blocking / should fix / note, number them R1, R2, ..., and mark which reviewer found each. Merge duplicates and keep the higher severity. Do not drop, soften or argue with any finding, and do not fix anything yet.
4. Ask me which findings to fix. With up to 4 findings use AskUserQuestion (multi-select); with more, show the numbered list and ask me to answer with numbers (e.g. "fix R1, R3; reject R2"). That is my decision, not yours, including for blocking findings.
5. Record my decisions in `docs/reviews/<spec number>-<kebab-name>.md`: each finding with its group, my decision (fix / reject) and, for rejected ones, my reason in one line (ask me for it). Also ask me for the topic's cost (the amount I see in my Claude usage for the work on this topic; "unknown" is fine) and write it as the `Cost:` line. Commit it without asking: `<spec number> review: decisions by <git user.name>`.
6. Fix only the ones I picked, one commit each (`<spec number> review: fix <what>`), and run the tests. If a fix needs a decision, ask me and add the answer to the review file and the spec's Decisions table.
7. If anything was fixed, run only the reviewers whose findings were fixed once more, on the new commits, and show me the result.
8. If the spec says quality impact = yes and there is no eval result yet, ask me whether to run `/eval` or to add the `run-evals` label to the PR.
9. For every finding that a rule, a checklist item, a test layer or better planning would have prevented, append an entry to `docs/learnings.md` and commit it.
10. Draft the PR: title `<spec number> <feature name>`; body with the goal, the AC → proof table, decisions taken during the build, eval before/after if any, a link to `docs/reviews/<file>`, and `Closes #<issue from the spec>`. Show it and ask me whether to open it.
11. After my OK: `git push -u origin HEAD` (use `--force-with-lease` only if the branch was pushed before and has been rebased since, and say so) and `gh pr create --title ... --body ...`. CI and the automated PR review then run. Merging is mine; never merge.
