---
name: eval
description: Run the paid eval suite and compare with the baseline on main. Use before merging changes to prompts, retrieval, chunking or model config.
disable-model-invocation: true
allowed-tools: Bash(./mvnw * -Peval *) Bash(git stash *) Bash(git checkout *)
---
Run the eval suite for the current change and compare it with the last baseline.

1. Make sure `docker compose up -d` is running and the working tree builds (`./mvnw -q test`).
2. Run `./mvnw -q verify -Peval`. Results are written to `target/eval/results.json`.
3. Compare with `src/test/resources/eval/baseline.json`:
   - recall@5, answer correctness, "don't know" correctness, attack cases refused
   - mean cost per question (EUR), p95 latency
4. Report a table: metric | baseline | now | change, and mark any metric below its threshold in `docs/spec.md`.
5. List the 5 worst failing cases with question, expected source, retrieved sources and the answer.
6. Do not update `baseline.json` unless I ask. If asked, update it in a separate commit.

Each case runs 3 times (models are non-deterministic); report the mean, and say when variance is high.
