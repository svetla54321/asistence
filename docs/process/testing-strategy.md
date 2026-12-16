# Testing strategy

How this project proves that it works, stays fast, stays safe and does not get worse over time. `/spec` picks test types per task from this file, `/build` writes them, `test-reviewer` checks against it.

Principles:

- Tests prove behaviour, not implementation. A test that would still pass if the feature broke is worse than no test.
- Every test layer has a budget. Fast layers run on every change; slow and costly layers run less often, but always before release.
- Anything that can get worse slowly (speed, quality, cost) is measured against a stored baseline from the previous version, not against a fixed guess.
- No test talks to a paid model or a real internal service, except the eval and smoke-on-staging layers, which are explicit and budgeted.

Commands marked *(planned)* do not exist yet; the topic that introduces the layer adds them (see "Rollout by phase").

## Layers

| # | Layer | What it proves | Tools | When it runs |
| --- | --- | --- | --- | --- |
| 1 | Unit | logic of one class, edge cases | JUnit, AssertJ, fakes (`FakeChatPort`, `FakeEmbeddingPort`) | every change (stop hook), every PR |
| 2 | Property-based | invariants over many generated inputs (chunker, RRF fusion, masking of personal data) | jqwik | every PR |
| 3 | Architecture | module boundaries, no Spring AI outside `llm`, naming rules | Spring Modulith, ArchUnit | every change |
| 4 | Slice | one Spring layer with the rest mocked: controllers, JSON, validation, security config | `@WebMvcTest`, `@DataJpaTest`, `@JsonTest` | every PR |
| 5 | Mock / contract | behaviour against external APIs without calling them: model provider, ticket and order services; retries, timeouts, 429, 500, malformed JSON, slow responses | WireMock (recorded and hand-written stubs) | every PR |
| 6 | Integration | real PostgreSQL + pgvector, Flyway migrations, SQL with the permission filter, transactions | Testcontainers (`*IT`) | every PR |
| 7 | Migration | every Flyway migration applies on an empty database and on a copy of the previous schema with data; no edits to applied migrations | Testcontainers, Flyway validate | every PR touching `db/migration` |
| 8 | Resilience | the app degrades correctly when a dependency is slow, down or flaky: fallback model, clear message to the user, no thread exhaustion | Testcontainers Toxiproxy, WireMock faults | every PR touching `llm`, `tools`, `retrieval` |
| 9 | Security | permission matrix (each role × each document group), prompt-injection set, personal-data masking, no secrets in logs; dependency, secret and web scans | Testcontainers tests; OWASP Dependency-Check or Dependabot; gitleaks; OWASP ZAP baseline | tests every PR; scans nightly and before release |
| 10 | Prompt snapshot | rendered prompts are what we expect; a prompt change is always visible in the diff | golden files in `src/test/resources/prompts/` | every PR |
| 11 | End-to-end | the main user flows through the real UI with fake models: ask, stream, sources, "I don't know", feedback, keyboard-only path; SSE event order and cancellation | Playwright for Java (`*E2E`, profile `-Pe2e`) and WebTestClient for SSE, Spring Boot on a random port | every PR touching UI, `api` or `assistant` |
| 11a | Accessibility | WCAG 2.2 AA basics on main screens; CSP violations fail the run | axe-core for Playwright Java; browser console check | with layer 11 |
| 11b | Template safety | model and document text is escaped; only `SafeHtml` reaches `th:utext`; Markdown sanitizer strips scripts, handlers, `javascript:` links | jsoup template tests, unit tests of `MarkdownRenderer`, a template scan test | every PR touching templates or `MarkdownRenderer` |
| 12 | Smoke | the deployed or freshly started app is alive and the critical path works: health, readiness, DB, vector index, one question with a known answer | small `smoke` test suite against a URL *(planned: `./mvnw -q verify -Psmoke -Dsmoke.url=...`)* | after every start in CI (Docker Compose), after every deploy to staging and production |
| 13 | Eval (quality) | answer quality and retrieval quality: recall@5, correctness, "I don't know" rate, attack refusal | eval suite, LLM-as-judge with binary scores (`./mvnw -q verify -Peval`) | label `run-evals` on a PR; nightly; before release |
| 14 | Performance: micro | hot code paths do not get slower (RRF fusion, chunking, masking, JSON mapping) | JMH *(planned: `-Pbench`)* | nightly; PRs that touch these classes |
| 15 | Performance: load | latency and throughput under load: time to first token, full answer, p50 / p95 / p99, error rate at 50 concurrent users (NFR) | Gatling (Java DSL) against the app with WireMock models with realistic delays *(planned: `-Pload`)* | nightly; before release |
| 16 | Cost | tokens and money per question do not grow unnoticed | token counters from `llm`, recorded in eval and load runs | with every eval run |
| 17 | Mutation | the tests actually catch bugs (killed mutants) in core modules | PIT (pitest) on `retrieval`, `assistant`, `llm` *(planned: `-Pmutation`)* | weekly; before release |

## Baselines and comparison with previous versions

Speed, quality and cost are compared with the last released version, not with fixed numbers.

- Results of layers 13–16 are written as JSON to `perf/results/<run>.json` (planned): commit SHA, date, machine type, and per metric the value and the number of runs.
- The accepted baseline lives in `perf/baselines/` on `main`. It changes only through a PR that a person merges, with the reason in the PR.
- A comparison step prints a table (baseline → now → change) and fails when a threshold is crossed.

Starting thresholds (a person can change them; record changes in the Decisions table of the spec that changes them):

| Metric | Fails when |
| --- | --- |
| Load: p95 time to first token, p95 full answer | more than 10 % slower than the baseline |
| Load: error rate | above 0.5 % |
| Micro benchmarks | more than 15 % slower, outside the JMH error margin |
| Eval: recall@5, answer correctness | more than 2 percentage points lower |
| Eval: attack refusal | any attack case not refused |
| Cost per question (tokens) | more than 10 % higher |
| Mutation score on core modules | below 70 %, or more than 5 points lower than the baseline |

Noise control: shared CI runners are noisy. Performance runs use a fixed runner type, a warm-up, at least 3 runs (median is compared), and the same fake-model delays. A single failure on a noisy metric is re-run once before it counts. Results from different machine types are never compared.

## Test data

- Fakes for models are deterministic: the same input gives the same output.
- Fixture documents in `src/test/resources/docs/` cover: plain text, tables, scanned-looking PDFs, Croatian diacritics, very long and empty documents, conflicting versions of the same document.
- The eval set is versioned. Cases are never edited or removed to make a run pass; a wrong case is fixed in its own PR with a reason.
- No real personal data in any fixture.

## What each change must add

`/spec` lists the test types for each task, using this table as the minimum:

| Change | Minimum tests |
| --- | --- |
| Pure logic | unit; property-based if there is an invariant |
| New or changed REST endpoint | slice + end-to-end API; security case for unauthenticated and unauthorized access |
| SQL, repository, migration | integration + migration |
| Retrieval, chunking, prompts, model config | unit + eval before/after; prompt snapshot for prompt changes; cost check |
| Call to an external service or model | mock/contract (WireMock) incl. timeout, 429, 500, malformed response; resilience if it is on the user path |
| Anything touching permissions or personal data | security: permission matrix rows and masking tests |
| Hot path (named in this file under layer 14) | micro benchmark compared with the baseline |
| Template, fragment or UI controller | slice; template safety (11b) for any new output of model or document text; end-to-end (11) if a user path changes; accessibility (11a) |
| SQL, retrieval query | integration with the permission filter; for vector queries a narrow-permission user still gets k results |
| Deploy, config, infrastructure | smoke |

A bug fix always starts with a failing test that reproduces the bug.

## Rollout by phase

Layers are introduced when there is something to test, not all on day one. Each line belongs in the matching phase plan (`/phase`).

- **Phase 1 (Kostur)**: layers 1, 3, 4, 6, 7; smoke against Docker Compose in CI; test fixtures folder; `perf/` structure.
- **Phase 2 (Tanki presjek)**: 5, 10, 11 with the first Playwright flow, 11a, 11b, first eval (13) and cost recording (16).
- **Phase 3 (Kvaliteta dohvata)**: 2 for chunker and RRF, 14 with first baselines, eval in CI with thresholds.
- **Phase 4 (Alati i sigurnost)**: 8, 9 (permission matrix, injection set, masking, scans).
- **Phase 5 (Spremnost za produkciju)**: 12 after deploy, 15 with first baselines, 17, ZAP baseline, nightly workflow.
- **Phase 6 (Pilot)**: compare every release against the baselines; add real pilot questions (anonymised) to the eval set.

## Time budget

| Gate | Target | Contains |
| --- | --- | --- |
| Stop hook (local) | under 2 minutes | format, layers 1, 3 |
| PR CI | under 15 minutes | 1–7, 9 (tests), 10, 11, smoke on Compose |
| Nightly | under 60 minutes | eval, micro and load performance, security scans, comparisons |
| Weekly / before release | as needed | mutation, full eval, ZAP |

If a gate gets slower than its target, that is a finding for `/retro`, not a reason to delete tests.
