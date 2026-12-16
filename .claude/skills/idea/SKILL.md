---
name: idea
description: Find and compare candidate features outside a phase plan, with broad thinking and four planning advisors; open a GitHub issue for the one I pick. No spec, no code.
disable-model-invocation: true
arguments: topic
---
Help me pick the next feature. Optional focus: $topic

Planning step for work that is not part of a `/phase` plan. Follow `docs/process/planning-playbook.md`. I choose; you widen the view. Do not write a spec or code here.

1. Gather context, read-only: the playbook, open entries in `docs/learnings.md`, `docs/spec.md`, `docs/phases/`, `docs/specs/`, `docs/adr/`, open issues (`gh issue list --state open --limit 50`), and if present `docs/feedback/`, the latest eval report, `TODO` / `FIXME` in `src/`.
2. Start the four planning advisors in parallel, in one message: `product-planner`, `architecture-planner`, `risk-planner`, `challenger`. Ask each for the most valuable next features from its perspective, including at least one unusual idea.
3. Merge into 5–8 candidates, deliberately mixed: obvious next steps, small quick wins, risk reducers, and at least one unconventional idea. For each, in two or three lines:
   - what changes for whom, and the success measure
   - why now (cite the requirement, phase, eval gap, feedback or issue)
   - size: S (≤1 day), M (2–4 days), L (must be split)
   - dependencies, main risk, and the challenger's objection if any
   Every candidate points to a source in the repo or an issue; do not invent business needs. Recommend one and say why.
4. Ask me framing questions first if the focus is unclear (AskUserQuestion): what matters most right now (value, risk, learning, speed), constraints, anything off limits.
5. Ask me to pick one, combine some, change one, or give my own idea (AskUserQuestion). Do not choose for me.
6. Draft the issue and show it to me: short user-facing title; body with the problem, users, expected outcome and success measure, sources, the other candidates considered and why this one was picked, open questions for `/spec`, and "Spec: run /spec <issue number>". Label `idea`.
7. After my OK: `gh issue create --title ... --body ... --label idea`, then print the number and URL.
8. End with the next step: `claude -w <issue number>-<kebab-name>` and `/spec <issue number>` there.
