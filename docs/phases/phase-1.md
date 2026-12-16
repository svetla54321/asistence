# Phase 1 – Kostur (walking skeleton)

Status: approved (Luka Svetlečić, 2026-12-16)
Milestone: Faza 1 – Kostur (#1)
Related: docs/spec.md §Faze isporuke, docs/process/testing-strategy.md §Rollout by phase, docs/process/pilot-run.md

## Goal

A base that makes every later topic cheap and safe: a build whose module boundary tests catch real violations, the first Flyway schema, `ChatPort`/`EmbeddingPort` with fakes, Compose, and a CI that actually runs. On top of that, one thin request goes end to end with fakes, so the guardrails have real code to check and the phase ends with a measured number.

Phase 1 is also the pilot of the AI development workflow (`docs/process/pilot-run.md`). Code and process carry equal weight; the phase may stretch to about 3 weeks (25–30 h) so the pilot overhead fits.

## Done when

1. CI on `main` runs Spotless, unit tests, `ModularityTest`, `ArchitectureTest` and the `*IT` tests. No step is green because it was skipped.
2. A planted module boundary violation fails the build (evidence in the PR of topic A).
3. On a clean clone, `docker compose up` starts the whole stack including the app, and `/actuator/health` is UP. `./mvnw spring-boot:run` also starts the app for development, with the infrastructure started by spring-boot-docker-compose.
4. The smoke suite runs in CI against Docker Compose: health, readiness, database, vector index, one question with a known answer.
5. Measured and recorded in `perf/results`: cold start time, PR CI wall time, p50 of the skeleton request. No thresholds yet; this is the first baseline.
6. At least one topic went through the whole workflow (`/spec`, `/build`, `/review`, PR, CI, merge).

Topic E proves points 3, 4 and 5 together; it is the last topic of the phase.

Original line in `docs/spec.md`: "build i testovi prolaze u CI-u, aplikacija se diže jednom naredbom". It could not be checked: CI was green on a repo with no `pom.xml` because the build steps were skipped.

## Big picture

- What the phase really has to deliver: the base for phase 2 (ingestion, vector retrieval, web chat with SSE, synthetic corpus, first eval) and a first honest run of the workflow.
- What the phase definition was missing: a measured number (the spec's own rule for every phase), a checkable done-when line, an `ingestion_run` table and `UNIQUE(source, source_ref)` in the data model, a `tsv` column that needs a title `chunk` does not have, a primary key decision, a data access ADR. "VectorStore" in the stack table contradicts the module rules. The repo was not set up as `pilot-run.md` step 2 expects (public repo, `main` unprotected, no secret scanning or Dependabot, Claude review failing without a key). `.gitattributes` does not cover `mvnw`.
- The challenger's strongest objection: a pure skeleton is a horizontal layer with no behaviour; empty modules make the boundary tests and the reviewers pass for nothing. Answered by choosing a thin walking skeleton.
- AGENTS.md already exists; the phase item "AGENTS.md s pravilima arhitekture" is covered. Topic A makes its commands true (`-DskipUnitTests`, `-Peval`, `spotless`, profile `local`).

## Decisions

All decided by Luka Svetlečić on 2026-12-16.

| # | Decision | Options considered | Answer |
| --- | --- | --- | --- |
| P1 | Shape of the phase | thin walking skeleton with fakes; pure skeleton with real classes and negative fixtures; merge phases 1 and 2 | Thin walking skeleton: one JSON endpoint, a fictional user, one seeded document, SQL with the `allowed_groups` filter, fakes, an answer with a source. No UI, SSE or real models. |
| P2 | Goal and time | code and pilot equally, may slip to ~3 weeks; code first with a 20 h cap; pilot first | Both equally; the phase may take about 3 weeks. |
| P3 | Pilot coverage | lite mode and parallel worktrees both; lite only; neither | Both, on purpose: topic C is lite, wave 2 runs two topics in parallel. Merge conflicts count as pilot findings. |
| P4 | Done-when | sharpened plus a pilot item; sharpened only; as written | Sharpened plus the pilot item (see "Done when"). |
| P5 | "Starts with one command" | `docker compose up` including the app image; `./mvnw spring-boot:run` with spring-boot-docker-compose; both | Both. |
| P6 | Bootstrap of the build | time-boxed version spike in the first topic; person generates from Initializr; builder writes the pom without a spike | Spike as the first task of topic A. GA artifacts from Maven Central only. |
| P7 | V1 schema scope | `document` + `chunk` with fixes; all five tables plus `ingestion_run`; exactly as in the spec | `document` + `chunk`, corrected. Other tables arrive with their features, once retention is decided. |
| P8 | Security in the skeleton | deny-by-default with fictional users; deny-all without users; nothing until phase 4/5 | Deny-by-default, `/actuator/health` public without details, fictional in-memory users and groups in profile `local` (ADR 0006), role `ADMIN`. No OIDC (phase 5). |
| P9 | Tracing | OTel starter with `trace_id` in logs and optional local Grafana; `trace_id` in logs only; full OTel and Grafana always on | Boot 4 OpenTelemetry starter, `trace_id`/`span_id` in logs with a test, OTLP export configurable and off by default, `grafana/otel-lgtm` under Compose profile `observability`. |
| P10 | Ollama | Compose profile, not in CI; not until phase 2; always on with model pull | Compose profile `embeddings`, no automatic model pull, not part of the CI smoke or readiness. |
| P11 | Repo settings | person sets them before topic 1; chore PR in wave 1; later | Person, before topic 1 (see "Before wave 1"). `dependabot.yml` and SHA pins go into topic C. |
| P12 | Claude review in CI | label only with a spend limit; off for the pilot; OAuth token; every push | Runs only on a label, with a monthly spend limit. Changed in topic C. |
| P13 | Package root | keep `com.example.assistant`; real name now; personal namespace | Keep `com.example.assistant`. A rename to `hr.primjer.assistant` was considered and not approved; AGENTS.md stays unchanged. |
| P14 | Where `docs/spec.md` gets fixed | phase 1 and obvious errors in the plan PR, schema in its topic; everything in the plan PR; only in topics | Plan PR: phase 1 text, "JUnit/Gradle" to Maven, "VectorStore" removed. Schema gaps: Documentation task of topic B. |
| P15 | Dev environment | Docker Desktop on a personal machine; Rancher Desktop on a company machine; Docker Engine in WSL2 | Docker Desktop (WSL2) on a personal machine. README quickstart notes WSL memory for Ollama and `core.longpaths`. |
| P16 | Where cross-cutting design choices are made | in the owning topic's `/spec`; now at phase level | In the owning topic's `/spec`, with an ADR where boundaries or the data model change (see the topics). |
| P17 | Topic split | B: five topics in four waves; A: six topics with more parallel work | B. |

## Pre-mortem

| Likely reason for failure | Mitigation |
| --- | --- |
| Boot 4, Spring AI 2.x, Spring Modulith, Testcontainers and Spotless versions do not fit Java 25 or each other; builders write Boot 3 coordinates | Topic A starts with a time-boxed spike; all versions pinned through BOMs; Maven Enforcer `requireJavaVersion 25`; no Spring AI provider starters in phase 1 |
| `mvnw` committed from Windows with CRLF or without the exec bit; CI fails with "permission denied" | Topic A acceptance criteria: `.gitattributes` rules for `mvnw`/`mvnw.cmd`, `git ls-files -s mvnw` shows `100755`, wrapper checksum set |
| Boundary tests pass on empty modules and prove nothing | Walking skeleton puts real code in the modules; topic A adds planted violations that must fail |
| Process overhead eats the budget and the pilot is abandoned | Five topics, one lite; time per step logged in the pilot notebook; phase allowed to take ~3 weeks |
| Parallel topics collide on `pom.xml`, migrations or host ports | Wave 2 topics share no files; one migration per wave with numbers assigned here; ports from env variables; Testcontainers on random ports |
| V1 has a mistake and the protect-paths hook blocks editing it | The whole V1 DDL is settled in topic B's `/spec` and written in one task; fixes go forward as new migrations (cheap until real data) |

## Risks

| Risk | Likelihood | Impact | Mitigation or accepted |
| --- | --- | --- | --- |
| CI over 15 min once the image build and Compose smoke run | low–med | med | no Ollama in CI; Maven and layer cache; PR CI time is measured (done-when 5) |
| Claude review red or costly on every PR | high until topic C | low | label trigger and spend limit (P12); a red run before that is a known false alarm |
| First build hits the stop hook timeout (cold `~/.m2`) | med | med | run the first `./mvnw test` by hand before `/build` of topic A |
| `/build` stops at permission prompts for `docker compose` / `docker build` | med | med | person adds allow rules in `.claude/settings.json` before topics B and E |
| Process check false alarms on the first PRs | high | low | logged as pilot findings, not failures; `process-override` exists |
| Example spec `docs/specs/001-hybrid-retrieval.md` (draft, phase 3) is mistaken for real work or counted by `scripts/metrics.py` | med | low | accepted for now; noted for `/retro phase 1` |

## Assumptions

| Assumption | How we check it | If wrong |
| --- | --- | --- |
| Spring AI 2.x GA works with the chosen Boot 4.x minor | spike in topic A | pin the Boot minor that Spring AI supports; Spring AI is not needed in phase 1 code anyway |
| `pgvector/pgvector:0.8.2-pg18` exists for arm64 | `docker manifest inspect` in topic B | pick the newest multi-arch tag; record it in topic B's spec |
| Docker Desktop on the dev machine has enough memory for Postgres, the app and optional Ollama | first `docker compose up` in topic B/E | Ollama stays off locally until phase 2 |
| `claude -w` sets `CLAUDE_PROJECT_DIR` to the worktree root, so the hooks read the spec on that branch | first `/spec` in a worktree | note in learnings; run topics from the main checkout |
| Spec schema questions that depend on open questions (permission source, retention) do not affect `document`/`chunk` | topic B's `/spec` | keep `allowed_groups TEXT[]`; revisit when the permission source is decided |

## Before wave 1 (person only)

- Ruleset on `main`: required checks `CI` and `Process checks`, no force push or deletion, admin bypass allowed, no "up to date" requirement.
- Secret scanning with push protection; Dependabot alerts.
- A key or `CLAUDE_CODE_OAUTH_TOKEN` for the Claude review workflow, with a monthly spend limit.
- Allow rules for `docker compose` and `docker build` in `.claude/settings.json` (settings change only by a person).
- `git config --global core.longpaths true`.

## Checklist walk (phase level)

Covered: scope, security and permissions (P8), data (P7), failure (fakes, health and readiness), observability (P9), cost (P12, pilot time), dependencies (P11, settings), operations (README quickstart, `.env.example`, runbook stubs in each topic's Documentation task).
Skipped as not relevant to phase 1: users and UX (UI starts in phase 2), AI quality and evals (phase 2), rollout and deploy (phase 5), scale beyond the first p50 measurement (phase 5).

## Waves

| Wave | Topics | Runs |
| --- | --- | --- |
| 1 | A (#2) | alone |
| 2 | B (#3), C (#4) | in parallel |
| 3 | D (#5) | alone |
| 4 | E (#6) | alone |

Migration numbers: V1 belongs to topic B. V2 is reserved for topic D if its seed data goes in as a migration. No other topic adds a migration in phase 1.

## Topics

### A – Build and module skeleton (issue #2)

- Outcome: a Maven project that builds in CI, with six modules whose boundaries fail the build when broken.
- Mode: full. New dependencies, module boundaries.
- Covers: phase items "Spring Boot projekt s modulima", "ArchUnit test granica"; NFR Zamjenjivost (ports); test layers 1 and 3; done-when 1, 2 and 6.
- Scope: version spike; `pom.xml` with BOMs, Spotless, Surefire/Failsafe split with `skipUnitTests`, Enforcer, an empty `eval` profile; `mvnw` with LF and exec bit; `.gitattributes`; package `com.example.assistant` with `api`, `assistant`, `retrieval`, `ingestion`, `llm`, `tools`; `ChatPort` and `EmbeddingPort` with fakes; `ModularityTest` and `ArchitectureTest` with planted violations; remove the "skip when no pom.xml" step from `ci.yml`; config layout that lets later topics add their own files; README quickstart.
- `/spec` must settle: a `shared` module for types like the current user (amends ADR 0001), port shapes including `ChatPort` streaming, whether the fakes also run inside the app (the smoke and phase 2 UI tests need that), formatter choice from the spike.
- Depends on: nothing. Spike first.
- Shared files: creates `pom.xml`, `application.yml`, `mvnw`, `.gitattributes`; edits `.github/workflows/ci.yml`.

### B – Database and local infrastructure (issue #3)

- Outcome: Flyway V1 applies on Postgres with pgvector, in Compose and in Testcontainers.
- Mode: full. Data model, migration, new dependencies.
- Covers: phase items "Docker Compose", "Flyway shema"; NFR Reproducibilnost (`embedding_model` column); test layers 6 and 7.
- Scope: `docker-compose.yml` with `pgvector/pgvector:0.8.2-pg18` (ports bound to 127.0.0.1, from env with defaults, healthcheck), Ollama under profile `embeddings`; spring-boot-docker-compose for the dev loop; V1 with the `vector` extension, `document` (with `UNIQUE(source, source_ref)`) and `chunk` (`vector(1024)`, `tsv`, HNSW, GIN on `allowed_groups`); Testcontainers configuration reading the image tag from the same place as Compose; migration test; `.env.example` that works without a `.env`; database health.
- `/spec` must settle: data access (JdbcClient, Spring Data JDBC or JPA) with an ADR, primary key type (UUIDv7, UUIDv4, bigint plus public UUID) with an ADR, what `tsv` is built from, the exact V1 DDL, which module owns the `chunk` table.
- Depends on: A.
- Shared files: `pom.xml` (dependency lines), creates `docker-compose.yml`, own config file, `src/main/resources/db/migration/V1__*.sql`, `.env.example`.
- Documentation task: update the data model section of `docs/spec.md` (document and chunk as built, remaining tables marked with the phase that adds them, `ingestion_run` and `UNIQUE` gaps noted).

### C – CI and repo hygiene (issue #4)

- Outcome: CI costs nothing by surprise, dependencies are watched, and `perf/` has a result format.
- Mode: lite. No code, no new dependency, easy to undo. If `/spec` judges the workflow changes security-relevant, it switches to full (a decision for the person).
- Covers: P11, P12; testing-strategy item "`perf/` structure".
- Scope: Claude review workflow triggered by a label; `.github/dependabot.yml` for Maven, GitHub Actions and Docker; third-party actions pinned by SHA; `perf/results` and `perf/baselines` with a README describing the JSON format.
- Depends on: A (Maven ecosystem exists). Runs in parallel with B; they share no files.
- Shared files: `.github/workflows/*.yml` (pins and trigger), `.github/dependabot.yml`, `perf/`.

### D – Walking skeleton: question to answer with a source (issue #5)

- Outcome: a fictional user asks over a JSON endpoint and gets a fake answer citing a seeded document they may read; a user without the group gets nothing.
- Mode: full. Security, permissions, SQL.
- Covers: F3 and F5 in skeleton form; test layers 4 and 6; testing-strategy item "test fixtures folder"; done-when 5 (p50 of the skeleton request).
- Scope: Spring Security deny-by-default, actuator `health` and `info` only, fictional users and groups in profile `local`; a JSON endpoint; one synthetic seeded document and chunk; retrieval SQL with the `allowed_groups` filter using `FakeEmbeddingPort`; `FakeChatPort` answer with the source; slice tests for 401/403; integration test that a user without access gets no chunk; `src/test/resources/docs/` with a README of planned fixture categories; p50 measured.
- `/spec` must settle: endpoint shape (relation to `/api/conversations/{id}/messages` in the spec), how seed data gets in (V2 is reserved), where fictional users live, login mechanism for `local`.
- Depends on: A, B.
- Shared files: `pom.xml` (security starter), own config file, possibly `V2__*.sql`.

### E – Packaging, smoke and tracing (issue #6)

- Outcome: `docker compose up` starts the whole stack, CI runs a smoke suite against it, traces show up in logs, and the first numbers are recorded.
- Mode: full. New dependencies, infrastructure.
- Covers: phase item "OpenTelemetry"; testing-strategy item "smoke against Docker Compose in CI"; done-when 3, 4 and 5 (proves the done-when line).
- Scope: multi-stage Dockerfile on Temurin 25 (arch-neutral, arm64 in phase 5); app service in Compose; `grafana/otel-lgtm` under profile `observability`; OpenTelemetry starter with `trace_id` in logs and a test; smoke suite `-Psmoke` (health, readiness, database, vector index, one known question from topic D); CI smoke job; cold start, PR CI time and skeleton p50 written to `perf/results`.
- `/spec` must settle: base image and build cache, smoke runner (Maven profile against a URL), how the smoke job waits for health, the result JSON for these three metrics (format from topic C).
- Depends on: A, B, C, D.
- Shared files: creates `Dockerfile`; edits `docker-compose.yml`, `pom.xml` (OTel starter, `smoke` profile), `.github/workflows/ci.yml`.

## Coverage

| Item | Topic |
| --- | --- |
| Spring Boot project with modules | A |
| Docker Compose | B (infrastructure), E (app, profiles) |
| Flyway schema | B |
| OpenTelemetry | E |
| AGENTS.md with architecture rules | exists; A makes its commands true |
| ArchUnit boundary test | A |
| Test layers 1, 3 | A |
| Test layer 4 | D |
| Test layers 6, 7 | B (D adds the permission filter test) |
| Smoke against Compose in CI | E |
| Fixtures folder | D |
| `perf/` structure | C (format), E (first results) |
| Done-when 1, 2, 6 | A |
| Done-when 3, 4, 5 | E (D adds p50) |

## Changes to docs/spec.md in this plan

- Phase 1 description and done-when replaced with the walking skeleton and the sharpened line.
- "JUnit/Gradle zadatak" corrected to the Maven profile `eval`.
- "VectorStore" removed from the stack table: retrieval uses our own SQL on `chunk` so the permission filter stays in the query.
- New row in "Dnevnik odluka".

The Claude Docs original of the spec has to be updated to match.
