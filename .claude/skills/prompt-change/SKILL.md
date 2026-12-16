---
name: prompt-change
description: Change a system or task prompt safely (new version, eval, compare). Use whenever a task changes prompt wording or prompt structure.
arguments: prompt
---
Change the prompt `$prompt`.

1. Find the current version in `src/main/resources/prompts/$prompt/` (highest `v<N>.st`) and the config key that selects it.
2. Copy it to `v<N+1>.st` and make the change there. Released versions are never edited (a hook blocks it).
3. Prefer plain, specific instructions over emphasis (no ALL CAPS). Keep retrieved documents clearly separated from instructions.
4. Switch the config to `v<N+1>` and run `./mvnw -q test`.
5. Ask me before running `/eval`; then put the before/after table in the PR description.
6. If the new version is not better on the metrics that matter for the change, say so and keep the old version selected.
