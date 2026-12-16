# 001 – Hybrid retrieval with permission filter

Status: draft
Mode: full – retrieval quality change, security-relevant SQL
Issue: #<number>
Owner: <name>
Related: docs/spec.md §Tokovi (Odgovor na upit, koraci 4–5), §Sigurnost

## Problem and context

- Who: employees asking questions; support staff who answer what the assistant cannot.
- What hurts: vector search alone misses exact terms (document codes, names, contract numbers), so correct documents are not found.
- Why now: phase 3 "Kvaliteta dohvata", requirements F3 and F5.
- Success measure: recall@5 on the eval set (baseline set by this spec; phase 3 target ≥ 85 %).

## Goal

Retrieve the right document chunks for a question by combining vector and full-text search, so exact terms (codes, names, contract numbers) are found as well as paraphrases. Users only ever get chunks they are allowed to read.

## Options considered

| Option | Trade-off | Reversible? | Chosen |
| --- | --- | --- | --- |
| A: hybrid (vector + full-text) with RRF | finds exact terms and paraphrases; two queries per request | easy (config) | ✔ |
| B: vector search only, bigger top-k | simplest; still misses exact codes | easy | |
| C: full-text with query rewriting by the model | good on terms; extra model call, cost and latency | medium | |

Why A: biggest expected recall gain for exact terms at no model cost; options B and C stay possible later.

## Scope

- In: vector search (pgvector, cosine), full-text search (`tsv`), reciprocal rank fusion, permission filter, config keys.
- Out: reranker (spec 002), query rewriting (spec 003), Croatian stemming.

## Assumptions

| Assumption | How we check it | If wrong |
| --- | --- | --- |
| Most documents are text, not scans | ingestion report: share of chunks with empty text | add OCR topic before phase 3 ends |
| `simple` full-text config is good enough for Croatian codes and names | eval cases with exact terms | ADR for a Croatian dictionary |

## Risks (pre-mortem)

| Risk | Likelihood | Impact | Mitigation or "accepted by <name>" |
| --- | --- | --- | --- |
| Permission filter missed in one of the two queries | low | high (data leak) | integration test per query (AC2), security reviewer |
| Full-text dominates and hurts paraphrased questions | med | med | RRF instead of score sum; eval before/after |

## Acceptance criteria

- [ ] AC1: `HybridRetriever.retrieve(query, userGroups, k)` returns at most `k` chunks, merged with RRF from 20 vector + 20 full-text candidates (both numbers from config).
- [ ] AC2: Both SQL queries filter on `allowed_groups && :userGroups`; an integration test proves a user without access gets 0 chunks for a matching document.
- [ ] AC3: A query with an exact code that appears in one document (e.g. `HR-PRAV-2024-17`) returns that document first (integration test).
- [ ] AC4: recall@5 on the eval set is measured and reported in the PR (no threshold yet; this sets the baseline).
- [ ] AC5: `./mvnw -q test` and `./mvnw -q verify -DskipUnitTests` pass.

## Edge cases

- Empty or whitespace-only query → empty result, no DB call.
- User with no groups → empty result, no DB call.
- Full-text finds nothing (e.g. pure paraphrase) → vector results alone, still ranked.
- Same chunk found by both searches → appears once, with fused score.

## Decisions

| # | Question | Options | Chosen | By, date |
| --- | --- | --- | --- | --- |
| D1 | How to merge vector and full-text results? | A: reciprocal rank fusion (no tuning) / B: weighted score sum (needs tuning per corpus) | A | <name>, YYYY-MM-DD |
| D2 | Croatian stemming in full-text search now? | A: no, `simple` config, measure first / B: add a Croatian dictionary now | A | <name>, YYYY-MM-DD |

## Design notes

- Modules touched: `retrieval` only (uses `EmbeddingPort` from `llm`).
- New cross-module dependency: no.
- Config keys: `assistant.retrieval.vector-candidates`, `assistant.retrieval.text-candidates`, `assistant.retrieval.rrf-k` (default 60), `assistant.retrieval.top-k`.
- DB migration: none (indexes exist in V1).

## Tasks

### T1 – Retrieval config and result types
- [ ] done
- Tier: light – config record and properties, existing pattern · Size: ~60 lines, 3 files
- Test types: unit
- Files: `retrieval/RetrievalProperties.java` (record, `@ConfigurationProperties("assistant.retrieval")`), `retrieval/RetrievedChunk.java`, `application.yml`
- Tests first: `RetrievalPropertiesTest` – defaults (20, 20, 60, 5) bind; invalid values (≤0) fail startup.
- Covers: config part of AC1
- Depends on: –

### T2 – Reciprocal rank fusion
- [ ] done
- Tier: standard – pure algorithm with clear spec · Size: ~120 lines, 2 files
- Test types: unit, property-based (scores monotonic, no duplicates, size ≤ k), micro benchmark baseline
- Files: `retrieval/internal/RrfFusion.java`
- Tests first: `RrfFusionTest` – known ranks give known scores; chunk found by both lists appears once with summed score; one empty list returns the other list ranked; result cut to `top-k`.
- Covers: AC1 (fusion), edge cases "full-text finds nothing", "same chunk found by both"
- Depends on: T1

### T3 – Vector and full-text queries with permission filter
- [ ] done
- Tier: heavy – SQL with permission filter, security-critical · Size: ~150 lines, 2 files
- Test types: integration, security (permission matrix rows)
- Files: `retrieval/internal/ChunkSearchRepository.java` (two SQL queries, both with `allowed_groups && :userGroups`)
- Tests first: `ChunkSearchRepositoryIT` (Testcontainers) – user without the group gets 0 rows from both queries; exact code `HR-PRAV-2024-17` is the first full-text hit.
- Covers: AC2, AC3 (query level)
- Depends on: T1

### T4 – HybridRetriever
- [ ] done
- Tier: standard – wiring and orchestration of tested parts · Size: ~150 lines, 4 files
- Test types: unit, integration
- Files: `retrieval/HybridRetriever.java` (public API), wiring in `retrieval/internal/RetrievalConfig.java`
- Tests first: `HybridRetrieverTest` with a fake `EmbeddingPort` – blank query and empty groups return empty without calling the repository; results are fused and capped at `k`. `HybridRetrieverIT` – AC3 end to end.
- Covers: AC1, AC3, edge cases "empty query", "no groups"
- Depends on: T2, T3

### T5 – Baseline eval
- [ ] done
- Tier: light – run the eval and record numbers · Size: 0 code lines
- Test types: eval, cost
- Files: none in `src/main`; eval run only
- Tests first: –
- Covers: AC4 (recall@5 baseline in the PR), AC5
- Depends on: T4

### T6 – Documentation
- [ ] done
- Tier: light – docs only · Size: small
- Files: `README.md` (new `assistant.retrieval.*` settings), `.env.example`, `docs/runbooks/retrieval.md` (how to tune `ef_search` and top-k with evals), `docs/user/` (exact codes and names now found)
- Test types: none; the reviewer checks it
- Covers: definition of done "docs updated"
- Depends on: T1–T5

Coverage: AC1 → T1, T2, T4 · AC2 → T3 · AC3 → T3, T4 · AC4 → T5 · AC5 → every task

## Quality impact

- Affects retrieval: yes → `/eval`, before/after in the PR.
- Expected: higher recall@5 on questions with exact codes and names; similar on paraphrased questions.

## Rollout and operations

- No flag: retrieval is internal and covered by evals; rollback = revert the PR.
- Metrics: retrieval latency per query type (vector, text) in the trace.

## Open questions

- none
