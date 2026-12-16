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
