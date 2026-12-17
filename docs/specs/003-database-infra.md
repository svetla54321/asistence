# 003 – Database and local infrastructure

Status: approved
Mode: full – data model, first migration, new dependencies (JDBC, Flyway, Testcontainers, Docker Compose); fails every lite criterion in playbook section 9
Issue: #3
Owner: Luka Svetlečić
Related: docs/phases/phase-1.md topic B, docs/spec.md §Podatkovni model, ADR 0001, ADR 0006, ADR 0008 (draft, this topic), docs/process/testing-strategy.md layers 6 and 7

## Problem and context

- Who is affected and what they are trying to get done: the developer who runs the stack locally; topic D (#5), which needs `document` and `chunk` for its permission-filtered query; topic E (#6), which adds the app to Compose and runs the smoke suite; phase 2 ingestion and vector retrieval, and phase 3 hybrid retrieval, which build on this schema. No end user yet.
- What hurts today: there is no database, no Compose file and no migration. `config/db.yml` is only an optional import slot. D and E cannot start. If the schema is wrong, the only fix is a forward migration, and the permission column (`allowed_groups`, F5) is the part where a silent mistake is most expensive.
- Why now: phase 1, wave 2, in parallel with topic C (#4). D and E depend on it.
- Success measure:
  1. On a clean clone with Docker running and no `.env`, `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` starts Postgres through Compose, applies V1, and `/actuator/health/readiness` is UP. Time from command to UP is written into the T2 commit message (first baseline, no threshold).
  2. `./mvnw -q verify -DskipUnitTests` proves the schema by behaviour, not by "the context starts": Flyway history, indexes that the planner actually uses, the permission copy that cannot drift, and the CHECK constraints.
  3. `./mvnw -q test` still runs without Docker.

## Goal

A PostgreSQL 18 + pgvector database that starts the same way in Compose and in Testcontainers, with a V1 schema (`document`, `chunk`) that later phases can build on without editing it, and that cannot store a chunk with the wrong groups.

## Options considered

What V1 contains (the main approach):

| Option | Trade-off | Reversible? | Chosen |
| --- | --- | --- | --- |
| A: the `docs/spec.md` DDL for `document` and `chunk`, corrected: `tsv`, HNSW and GIN indexes included, keys, CHECKs, permission triggers, `ordinal` | indexes on an empty table cost nothing; phase 2 gets vector search and D tests a real query; `tsv` and HNSW parameters are fixed before evals exist, but can be changed by a forward migration in seconds at 100 documents | hard (forward migration only) | ✔ |
| B: no `tsv` and no HNSW; phase 3 adds them when it measures (challenger) | fewest choices locked in; two more migrations later, and phase 2 vector search runs without an index | hard | |
| C: HNSW now, `tsv` in phase 3 | vector index for phase 2, full-text only when hybrid retrieval starts | hard | |
| D: exactly the spec DDL, unchanged | no gaps fixed: no `UNIQUE(source, source_ref)`, nothing keeps `chunk.allowed_groups` correct, empty groups allowed | hard | |

Why A won: the challenger's objection (phase 3 choices without data) is answered by choosing cheap, reversible settings: `tsv` uses the `simple` config the AGENTS.md gotcha already requires, HNSW uses pgvector's default parameters, and changing either is a new migration on a small table. What is expensive to change later, keys, the permission copy and its constraints, is settled now (ADR 0008).

How the database runs in development and tests:

| Option | Trade-off | Reversible? | Chosen |
| --- | --- | --- | --- |
| A: `compose.infra.yaml` for infrastructure, used by spring-boot-docker-compose; `docker-compose.yml` includes it (E adds the app there); Testcontainers reads the image and init args from `compose.infra.yaml` | one source for the image; Dependabot (topic C) sees the tag; `spring-boot:run` never starts the app container | easy | ✔ |
| B: one `docker-compose.yml`, app under a profile in E | simpler file layout; whole stack needs `--profile app`, which changes done-when 3 | easy | |
| C: Testcontainers only (dev loop via a `TestApplication`), Compose in E | no Compose now; the dev loop differs from the deployed shape and the plan's done-when 3 | easy | |

## Scope

- In:
  - `compose.infra.yaml` (Postgres, Ollama under profile `embeddings`), `docker-compose.yml` that includes it, `.env.example`
  - dependencies: JDBC and Flyway starters, PostgreSQL driver, spring-boot-docker-compose (optional), Testcontainers PostgreSQL
  - `config/db.yml` (pool, Flyway, Compose disabled by default), Compose enabled in profile `local`
  - V1: `vector` extension, `document`, `chunk`, indexes, CHECKs, permission triggers (DDL below)
  - one shared Testcontainers Postgres for every `*IT`, `ApplicationContextIT` moved onto it
  - migration tests (layer 7) and schema behaviour tests (layer 6), a migration harness for D's V2
  - database health in the readiness group
  - docs: README, runbook for the local database, `docs/spec.md` data model, ADR 0008
- Out (explicitly not in this topic):
  - `conversation`, `message`, `feedback`, `ingestion_run` (phases 2–3, once retention is decided; noted in `docs/spec.md`)
  - any repository or other production Java code: the modules stay empty (`ArchitectureTest.EMPTY_IN_PHASE_1` unchanged)
  - seed data and the permission-filtered query (topic D, V2)
  - the app service in Compose, Dockerfile, smoke suite (topic E)
  - pulling an Ollama model (P10), any embedding call
  - backups, retention, a least-privilege app role or row-level security (phase 5; noted in ADR 0008)
  - Dependabot and action pins (topic C)

## Before `/build` (person only)

Claude may not change hooks or `.claude/settings.json`. These three changes are prerequisites; T1 checks them first and stops if one is missing (AC19).

1. `.claude/hooks/protect-paths.sh`: a migration counts as applied only when it is on `origin/main` (D17). Suggested change: replace `git -C "$CLAUDE_PROJECT_DIR" ls-files --error-unmatch "$REL"` in the migration block with `git -C "$CLAUDE_PROJECT_DIR" cat-file -e "origin/main:$REL"`.
2. `.env.example` is allowed (D16): in `protect-paths.sh` add a `.env.example) ;;` case before the `.env|.env.*` case; in `.claude/settings.json` the deny rules `Read(/.env.*)` and `Edit(/.env.*)` must not match `.env.example` (for example replace them with explicit `Read(/.env)`, `Read(/.env.local)`, `Read(/.env.*.local)` style rules, or add `Read(/.env.example)`, `Edit(/.env.example)` and `Write(/.env.example)` to `allow` and drop the two denies; deny wins over allow).
3. Docker allow rules (D18) in `.claude/settings.json`: `Bash(docker compose -f compose.infra.yaml up -d *)`, `Bash(docker compose -f compose.infra.yaml up -d)`, `Bash(docker compose config *)`, `Bash(docker compose -f compose.infra.yaml down)`. `down -v` stays a prompt.

## Version and image pins

Checked on 2026-12-17 on Maven Central and Docker Hub.

| Artifact | Pin | Note |
| --- | --- | --- |
| `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `spring-boot-docker-compose`, `spring-boot-testcontainers` | managed by Boot 4.2.0 | Boot 4 module names; no version in the pom |
| `org.flywaydb:flyway-database-postgresql` | managed (Flyway 12.11.0) | without it Flyway does not support PostgreSQL |
| `org.postgresql:postgresql` | managed (42.7.14) | `runtime` scope |
| `org.testcontainers:testcontainers-postgresql`, `testcontainers-junit-jupiter` | managed (Testcontainers 2.0.5) | Testcontainers 2 names; `org.testcontainers:postgresql` is banned by Enforcer; class `org.testcontainers.postgresql.PostgreSQLContainer` |
| Postgres image | `pgvector/pgvector:0.8.7-pg18-trixie` | amd64 + arm64 (Docker Hub); 0.8.3/0.8.4 fixed HNSW vacuum corruption (D9) |
| Ollama image | `ollama/ollama:0.40.23` | amd64 + arm64; profile `embeddings` only |

No fallbacks: if a managed artifact is missing in Boot 4.2.0, stop and ask.

## V1 DDL

`src/main/resources/db/migration/V1__create_document_and_chunk.sql`, written as below in T3. A change is allowed only when a test in T3 or T4 proves this text wrong; the builder records it as a "decided by Claude" row with the failing test.

```sql
-- document and chunk: ingestion writes, retrieval reads with its own SQL (ADR 0008).
-- chunk.allowed_groups is always copied from its document by the triggers below; do not write it.

create extension if not exists vector;

create table document (
    id              uuid primary key default uuidv7(),
    source          text not null check (source <> ''),
    source_ref      text not null check (source_ref <> ''),
    title           text not null,
    content_hash    text not null,
    allowed_groups  text[] not null,
    updated_at      timestamptz not null,
    ingested_at     timestamptz not null default now(),
    constraint document_source_source_ref_key unique (source, source_ref),
    constraint document_allowed_groups_check check (
        cardinality(allowed_groups) > 0
        and array_position(allowed_groups, null) is null
        and '' <> all (allowed_groups))
);

create table chunk (
    id               uuid primary key default uuidv7(),
    document_id      uuid not null references document (id) on delete cascade,
    ordinal          integer not null check (ordinal >= 0),
    section_path     text,
    content          text not null,
    token_count      integer not null check (token_count > 0),
    embedding        vector(1024) not null,
    embedding_model  text not null check (embedding_model <> ''),
    allowed_groups   text[] not null,
    tsv              tsvector generated always as (
                         setweight(to_tsvector('simple', coalesce(section_path, '')), 'A')
                         || setweight(to_tsvector('simple', content), 'B')) stored,
    constraint chunk_document_id_ordinal_key unique (document_id, ordinal),
    constraint chunk_allowed_groups_check check (
        cardinality(allowed_groups) > 0
        and array_position(allowed_groups, null) is null
        and '' <> all (allowed_groups))
);

-- the unique (document_id, ordinal) index also serves the foreign key
create index chunk_embedding_hnsw_idx on chunk
    using hnsw (embedding vector_cosine_ops) with (m = 16, ef_construction = 64);
create index chunk_tsv_idx on chunk using gin (tsv);
create index chunk_allowed_groups_idx on chunk using gin (allowed_groups);

create function chunk_copy_allowed_groups() returns trigger
    language plpgsql
    set search_path = pg_catalog, public
as $$
begin
    select d.allowed_groups into new.allowed_groups
    from document d
    where d.id = new.document_id;
    if not found then
        raise exception 'document % does not exist', new.document_id
            using errcode = 'foreign_key_violation';
    end if;
    return new;
end;
$$;

create trigger chunk_copy_allowed_groups
    before insert or update on chunk
    for each row execute function chunk_copy_allowed_groups();

create function document_propagate_allowed_groups() returns trigger
    language plpgsql
    set search_path = pg_catalog, public
as $$
begin
    update chunk set allowed_groups = new.allowed_groups where document_id = new.id;
    return null;
end;
$$;

create trigger document_propagate_allowed_groups
    after update of allowed_groups on document
    for each row
    when (old.allowed_groups is distinct from new.allowed_groups)
    execute function document_propagate_allowed_groups();
```

## Assumptions

| Assumption | How we check it | If wrong |
| --- | --- | --- |
| Boot 4.2's Compose support connects to `pgvector/pgvector` when the service has the label `org.springframework.boot.service-connection: postgres` | T2: `spring-boot:run` in profile `local` reaches readiness UP (AC4) | stop and ask; fallback is explicit `spring.datasource.*` in `application-local.yml` with the Compose port, which loses the random port (D14) |
| Flyway 12.11.0 supports PostgreSQL 18 without a blocking warning | T3: migrate log in the IT output; AC8 | note in learnings; Flyway override needs a person (new dependency version) |
| `spring.docker.compose.skip.in-tests` (default `true`) keeps Compose out of `@SpringBootTest`, also in profile `local` | T2: the `local` context in `ApplicationContextIT` uses the Testcontainers URL (AC6) | set `spring.docker.compose.enabled=false` in the test base |
| `@ServiceConnection` on one static container serves both contexts of `ApplicationContextIT` without a second container | T2: AC6 compares JDBC URLs | switch to a static container with `@DynamicPropertySource` in the base class |
| PostgreSQL 18 in the image accepts `--locale-provider=builtin --builtin-locale=C.UTF-8` through `POSTGRES_INITDB_ARGS` | T3: AC15 | stop and ask (D11 is a one-way choice) |
| Docker Desktop (WSL2) runs on the dev machine during `/build` | T1 runs `docker info` first | builder runs only `./mvnw -q test`; ITs and AC2–AC4 are rerun in `/review` |
| bge-m3 (ADR 0005) gives 1024-dimension vectors, matching `vector(1024)` | model card, checked in phase 2 before ingestion | a new column or table and full re-ingest (ADR, phase 2) |

## Risks (pre-mortem)

It is six months later and this topic caused trouble. Most likely reasons:

| Risk | Likelihood | Impact | Mitigation or "accepted by <name>" |
| --- | --- | --- | --- |
| A user sees a chunk they should not: `chunk.allowed_groups` drifted from its document, or an empty group list was treated as "everyone" | med | high (F5) | triggers copy the groups on every chunk write and on every document change; CHECKs reject `{}`, `NULL` and `''`; AC12, AC13 prove each path, including a direct write to `chunk.allowed_groups` |
| Flyway or an index silently did nothing and every test still passed (L10) | med | high | AC8 checks `flyway_schema_history` and `validate`; AC10 forces the planner onto each index with `enable_seqscan = off` and checks `EXPLAIN`; AC6 checks the container and its init args |
| A mistake in V1 is found after merge | med | med | V1 is fixable in place until it is on `origin/main` (D17); T4 tests behaviour before review; after merge only forward migrations, cheap while there is no real data |
| The pgvector image ships an HNSW bug or does not run on arm64 | low | high | 0.8.7 with the vacuum fixes, multi-arch checked on Docker Hub (D9); `vector` extension version asserted in AC8 |
| Locale change in a newer image corrupts the `UNIQUE(source, source_ref)` index | low | high | builtin `C.UTF-8` provider in Compose and Testcontainers (D11, AC15) |
| Image tag in Compose and Testcontainers drift apart after a Dependabot bump | med | med | tag exists only in `compose.infra.yaml`; `PostgresImage` reads it (D12, AC6) |
| Postgres exposed beyond the machine or with a known password in production | low | high | ports only `127.0.0.1::<container port>` (AC1); base `config/db.yml` has no URL or password, so production without env fails at startup (AC7); default password only in Compose for local use |
| PG18 volume mounted on the old path and data lost on restart | med | low | volume target `/var/lib/postgresql` checked by AC1 |
| CI slower or flaky because every context starts a container | med | med | one container per JVM (D15, AC6); CI time in the PR (AC20) |
| Stop hook needs Docker after this topic | low | med | no unit test touches Docker (AC5) |
| `/build` stops at a permission prompt for `docker compose` or `.env.example` | high without the person steps | med | "Before `/build`" list; T1 checks it first (AC19) |
| Triggers are logic hidden from Java readers; a phase 2 builder writes `chunk.allowed_groups` and wonders why it is ignored | med | low | comment at the top of V1; ADR 0008; runbook; AC12 test name says "is ignored" |

## Acceptance criteria

- [ ] AC1: `compose.infra.yaml` has service `postgres` with image `pgvector/pgvector:0.8.7-pg18-trixie`, port `127.0.0.1::5432` only, label `org.springframework.boot.service-connection: postgres`, a `pg_isready` healthcheck, a named volume mounted at `/var/lib/postgresql`, `POSTGRES_INITDB_ARGS` with `--locale-provider=builtin --builtin-locale=C.UTF-8`, and `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` as `${VAR:-default}`; service `ollama` with image `ollama/ollama:0.40.23`, profile `embeddings`, port `127.0.0.1::11434` only, a named volume for models and no model pull. Every published port of every service is bound to `127.0.0.1`, and no image uses `latest` or no tag. Proven by `ComposeFileTest` (unit, no Docker).
- [ ] AC2: `docker-compose.yml` includes `compose.infra.yaml` (top-level `include`); `docker compose config --services` lists `postgres`, and with `--profile embeddings` also `ollama` (output in the T1 commit message).
- [ ] AC3: `.env.example` lists every `${VAR:-default}` variable used in `compose.infra.yaml` with the same default (checked by `ComposeFileTest`), and states that no `.env` is needed; without a `.env`, `docker compose -f compose.infra.yaml up -d --wait` reports `postgres` healthy (output in the T1 commit message).
- [ ] AC4: Given a clean clone, Docker running and no `.env`, when `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` runs, then Compose starts `postgres` and not `ollama`, Flyway applies V1, and `curl -s http://localhost:8080/actuator/health/readiness` returns `{"status":"UP"}`. Command, output and time to UP in the T3 commit message.
- [ ] AC5: `./mvnw -q test` passes with Docker stopped (checked once in T2, output in the commit message); no class run by Surefire starts a container.
- [ ] AC6: every `*IT` uses one shared Postgres container: `ApplicationContextIT` (default and `local` profile contexts) and the schema ITs see the same JDBC URL; the container image and `POSTGRES_INITDB_ARGS` are read from `compose.infra.yaml` by `PostgresImage`, which fails with a message naming the file and service when either is missing.
- [ ] AC7: `config/db.yml` sets no datasource URL, username or password, sets the Hikari pool and Flyway options, and has `spring.docker.compose.enabled: false`; `application-local.yml` sets `spring.docker.compose.enabled: true` and `spring.docker.compose.file: compose.infra.yaml`. Proven by `DatabaseConfigTest` (unit, reads the YAML files).
- [ ] AC8: after the context starts, `flyway_schema_history` has version `1` with `success = true`, `Flyway.validate()` passes, and `select extversion from pg_extension where extname = 'vector'` equals the version in the image tag (`0.8.7`, parsed from the tag, not hard-coded).
- [ ] AC9: `document` and `chunk` have exactly the columns, types, nullability and defaults of the V1 DDL (`information_schema.columns`), including `embedding` as `vector(1024)`, `tsv` as a stored generated column, and the named constraints `document_source_source_ref_key`, `document_allowed_groups_check`, `chunk_document_id_ordinal_key`, `chunk_allowed_groups_check`.
- [ ] AC10: with `set local enable_seqscan = off`, `EXPLAIN` of `order by embedding <=> :q limit 5` uses `chunk_embedding_hnsw_idx`, of `tsv @@ websearch_to_tsquery('simple', :q)` uses `chunk_tsv_idx`, and of `allowed_groups && :groups` uses `chunk_allowed_groups_idx`; `pg_indexes` shows HNSW with `vector_cosine_ops`, `m='16'`, `ef_construction='64'`.
- [ ] AC11: Given a chunk with `section_path` `Pravilnik o radu > Godišnji odmor` whose content does not contain "pravilnik", when searching `websearch_to_tsquery('simple', 'pravilnik')`, then it is found, and `ts_rank_cd` ranks it above a chunk that has the word only in its content; `godišnji` matches and `godisnji` does not (no unaccent, `simple` config).
- [ ] AC12: `chunk.allowed_groups` always equals its document's: a chunk inserted with other groups or with none stores the document's groups; updating `document.allowed_groups` updates all its chunks in the same transaction; a direct update of `chunk.allowed_groups` is ignored; a chunk for a missing document fails with SQLState `23503`.
- [ ] AC13: inserts fail with SQLState `23514` for `document.allowed_groups` `{}`, `{NULL}`, `{''}` and `{hr,NULL}`, for `chunk.ordinal` `-1`, `token_count` `0`, empty `embedding_model`, empty `source` or `source_ref`; with `23505` for a duplicate `(source, source_ref)` and a duplicate `(document_id, ordinal)`; and with an error for an embedding of 768 dimensions.
- [ ] AC14: a document and a chunk inserted without `id` get UUIDs with `uuid_extract_version(id) = 7`; `ingested_at` defaults to the transaction time; deleting a document deletes its chunks.
- [ ] AC15: the test database has `datlocprovider = 'b'` and `datlocale = 'C.UTF-8'` in `pg_database`.
- [ ] AC16: `MigrationHarness` creates a fresh database in the shared container, migrates it to a target version, lets the test insert rows, then migrates to the latest version; `MigrationHarnessIT` uses it with target `1` on an empty database and with target `1` plus seeded rows, and `validate` passes after both.
- [ ] AC17: `/actuator/health` returns `UP` with no `components` in the body; the `readiness` health group contains `db` and the `liveness` group does not (`HealthEndpointGroups`).
- [ ] AC18: no class is added under `src/main/java` (`ArchitectureTest` empty-module list unchanged); `spring-boot-docker-compose` is `<optional>true</optional>`; Testcontainers uses `org.testcontainers:testcontainers-postgresql`; `./mvnw validate` passes Enforcer.
- [ ] AC19: before T1, the three person steps in "Before `/build`" are done: `.env.example` can be read and written, editing a tracked but unmerged file under `db/migration` is not blocked, and `docker compose -f compose.infra.yaml up -d` runs without a prompt (T1 records the checks in its commit message).
- [ ] AC20: CI's integration step runs the new ITs (Failsafe report in the job log names `V1SchemaIT`, `AllowedGroupsIT`, `MigrationHarnessIT`); the CI duration of the PR run is written in the PR description.
- [ ] AC21: `./mvnw -q test` passes (incl. `ModularityTest`, `ArchitectureTest`) and `./mvnw -q verify -DskipUnitTests` passes.

## Edge cases

Each one gets a test.

- `allowed_groups` empty, with a `NULL` element, with an empty string, with a `NULL` among valid groups → rejected (AC13, T4)
- chunk inserted with groups different from its document, or without groups → document's groups stored (AC12, T4)
- direct `update chunk set allowed_groups = …` → ignored (AC12, T4)
- document groups changed while its `content_hash` stays the same → chunks follow (AC12, T4)
- document groups updated to the same value → trigger does not fire, nothing changes (T4)
- chunk for a non-existent document → `23503` (AC12, T4)
- embedding with the wrong dimension → error (AC13, T4)
- duplicate `(source, source_ref)` and duplicate `(document_id, ordinal)` → `23505` (AC13, T4)
- `section_path` `NULL` → `tsv` built from content only, no error (T3)
- Croatian diacritics in content and query (AC11, T3)
- `compose.infra.yaml` missing the service, the image or the init args → `PostgresImage` fails with a clear message (AC6, T2 unit test)
- a port published as `5432:5432` or `0.0.0.0:…` → `ComposeFileTest` fails (AC1, T1; the test has a negative case on an inline YAML snippet)
- Docker stopped → `./mvnw -q test` still green (AC5, T2)

## Decisions

All asked in `/spec 3` on 2026-12-17.

| # | Question | Options considered | Chosen | By, date |
| --- | --- | --- | --- | --- |
| D1 | Planning mode | full / lite | full: data model, migration, new dependencies | Luka Svetlečić, 2026-12-17 |
| D2 | Data access | JdbcClient / Spring Data JDBC / JPA / jOOQ | JdbcClient with hand-written SQL (ADR 0008) | Luka Svetlečić, 2026-12-17 |
| D3 | Primary key type | `uuid default uuidv7()` / UUIDv7 plus deterministic chunk id / bigint plus public UUID / UUIDv4 from Java | `uuid default uuidv7()` in PostgreSQL 18 (ADR 0008) | Luka Svetlečić, 2026-12-17 |
| D4 | Keeping `chunk.allowed_groups` correct | DB triggers plus CHECK / application plus CHECK plus test / no copy, join `document` | triggers plus CHECK; empty, `NULL` and `''` groups rejected (ADR 0008) | Luka Svetlečić, 2026-12-17 |
| D5 | Owner of `document` and `chunk` | ingestion writes, retrieval reads with own SQL / `ChunkStore` in retrieval (new edge) / new `catalog` module | ingestion writes, retrieval reads; no new module edge (ADR 0008) | Luka Svetlečić, 2026-12-17 |
| D6 | What goes into V1 | spec DDL corrected, with `tsv`, HNSW, GIN / no `tsv`, no HNSW / HNSW only | spec DDL corrected, all indexes | Luka Svetlečić, 2026-12-17 |
| D7 | What `tsv` is built from | `section_path` (weight A) + `content` (B) / content only / copied `title` | `section_path` A + `content` B, `simple` config; ingestion puts the document title first in `section_path` (phase 2) | Luka Svetlečić, 2026-12-17 |
| D8 | Extra V1 columns | `chunk.ordinal` with `UNIQUE(document_id, ordinal)` / spec columns only / plus `chunk.content_hash` / plus `document.url`, `language` | `chunk.ordinal` with the unique constraint | Luka Svetlečić, 2026-12-17 |
| D9 | pgvector image | `0.8.7-pg18-trixie` / `1.0.0-pg18` / `0.8.2-pg18` from the plan | `pgvector/pgvector:0.8.7-pg18-trixie` | Luka Svetlečić, 2026-12-17 |
| D10 | Compose layout before topic E adds the app | `compose.infra.yaml` plus `include` in `docker-compose.yml` / one file, app under a profile / leave to E | `compose.infra.yaml` used by spring-boot-docker-compose; `docker-compose.yml` includes it and E adds the app there | Luka Svetlečić, 2026-12-17 |
| D11 | Database locale | builtin `C.UTF-8` / ICU `hr-HR` / image default | builtin `C.UTF-8` in Compose and Testcontainers | Luka Svetlečić, 2026-12-17 |
| D12 | Where Testcontainers gets the image tag | read from `compose.infra.yaml` / Java constant plus drift test / Maven property | read from `compose.infra.yaml` (image and init args) | Luka Svetlečić, 2026-12-17 |
| D13 | Number of ADRs | one "Persistence" ADR / two / Decisions table only | one: ADR 0008 | Luka Svetlečić, 2026-12-17 |
| D14 | Host port | random (`127.0.0.1::5432`) / fixed from env, default 5432 / fixed, default 15432 | random, bound to 127.0.0.1; Ollama the same | Luka Svetlečić, 2026-12-17 |
| D15 | Database for `@SpringBootTest` | one shared container for all `*IT` / context test without a datasource / container per class | one shared container per JVM via `IntegrationTestBase` (as `.claude/rules/tests.md` says) | Luka Svetlečić, 2026-12-17 |
| D16 | `.env.example` is blocked by the hook and settings | person exempts it / no env file / other name / person writes it | person exempts `.env.example` before `/build` | Luka Svetlečić, 2026-12-17 |
| D17 | Fixing V1 after it is committed but before merge | hook blocks only migrations on `origin/main` / fix as V2 and give D V3 / person edits V1 | person changes the hook to check `origin/main` | Luka Svetlečić, 2026-12-17 |
| D18 | Docker permission prompts during `/build` | person adds allow rules / no rules, manual check / accept prompts | person adds the rules listed in "Before `/build`" | Luka Svetlečić, 2026-12-17 |
| D19 | Small defaults | accept all / ask one by one | accepted: default DB password only in Compose, base `config/db.yml` without URL or password; `db` in readiness, not liveness; named volume at `/var/lib/postgresql`, `down -v` documented as deleting data; Ollama on a random port, no model pull; HNSW `m=16`, `ef_construction=64`; migration harness for D's V2 | Luka Svetlečić, 2026-12-17 |
| D20 | Technical details inside D10, D15 and D19 | – | decided by Claude, shown at approval: `application-local.yml` needs no password because the Compose service connection reads it from the service; `spring.docker.compose.lifecycle-management: start-only` so the database keeps running between app restarts; Hikari `maximum-pool-size: 5`, `connection-timeout: 3000` (milliseconds; Hikari binds a long, not a Duration; postgres-project §7); Ollama `0.40.23`; test support classes in the root test package `com.example.assistant` so Modulith sees no new module | Claude, 2026-12-17 |

## Design notes

- Modules touched: none in `src/main/java`. Resources: `config/db.yml`, `application-local.yml`, `db/migration/V1__create_document_and_chunk.sql`.
- New cross-module dependency? no. Table ownership is documented in ADR 0008 and in V1.
- New dependencies (pom): `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `org.postgresql:postgresql` (runtime), `spring-boot-docker-compose` (optional), test: `spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql`, `org.testcontainers:testcontainers-junit-jupiter`.
- Config keys added: `spring.datasource.hikari.*`, `spring.flyway.*` (locations default, `validate-migration-naming: true`), `spring.docker.compose.enabled|file|lifecycle-management`, `management.endpoint.health.probes.enabled: true`, `management.endpoint.health.group.readiness.include: readinessState,db`.
- DB migration: `V1__create_document_and_chunk.sql`. V2 stays reserved for topic D.
- Test support (all in `src/test/java/com/example/assistant/`): `IntegrationTestBase` (abstract, one static `PostgreSQLContainer` with `@ServiceConnection`, image and init args from `PostgresImage`), `PostgresImage` (reads `compose.infra.yaml` with SnakeYAML, which Boot already brings), `MigrationHarness` (creates `create database` per test in the shared container and runs `Flyway.configure()…target(…)`).
- Ollama has no service connection in phase 1; Boot ignores the service because its profile is not active.

## Tasks

One task = one reviewable commit (aim for under ~300 changed lines). The build stays green after every task.
`/build` runs each task in a fresh builder of its tier (`docs/process/model-routing.md`), commits it and ticks its box, without check-ins. It stops only for a decision that is not in the table above.

### T1 – Compose files and `.env.example`
- [ ] done
- Tier: standard – several config files with security-relevant port rules and a YAML-parsing test · Size: ~180 lines, 4 files
- First: check the "Before `/build`" steps (AC19) and `docker info`; stop and ask if a person step is missing.
- Files: `compose.infra.yaml`, `docker-compose.yml`, `.env.example`, `src/test/java/com/example/assistant/ComposeFileTest.java`
- Test types: unit (reads files, no Docker); manual Compose check with output in the commit message
- Tests first: `ComposeFileTest` – postgres image, ports, label, healthcheck, volume path, init args; ollama profile, port, volume, no command that pulls; every port bound to `127.0.0.1` (with a negative case on an inline YAML snippet `5432:5432`); no `latest`; every `${VAR:-default}` documented in `.env.example` with the same default
- Covers: AC1, AC2, AC3, AC19, edge case "port published without 127.0.0.1"
- Depends on: –

### T2 – Database dependencies, config and the shared test container
- [ ] done
- Tier: standard – known Spring Boot and Testcontainers patterns, one shared test base · Size: ~250 lines, 7 files
- Files: `pom.xml`, `src/main/resources/config/db.yml`, `src/main/resources/application-local.yml`, `src/test/java/com/example/assistant/IntegrationTestBase.java`, `src/test/java/com/example/assistant/PostgresImage.java`, `src/test/java/com/example/assistant/PostgresImageTest.java`, `src/test/java/com/example/assistant/DatabaseConfigTest.java`, `src/test/java/com/example/assistant/ApplicationContextIT.java` (extends the base; existing assertions kept)
- Test types: unit (`PostgresImageTest`, `DatabaseConfigTest`), integration (`ApplicationContextIT`)
- Tests first: `PostgresImageTest` (reads image and init args; clear failure for missing service, image or init args), `DatabaseConfigTest` (no URL, username or password in `config/db.yml`; Compose disabled by default and enabled with file and lifecycle in `local`), `ApplicationContextIT` new tests: same JDBC URL in both contexts, image of the running container equals `PostgresImage`, readiness group has `db` and liveness has not, `/actuator/health` UP without `components`
- Manual: with Docker Desktop stopped, `./mvnw -q test` passes (AC5); output in the commit message
- Covers: AC5, AC6, AC7, AC17, AC18, edge cases "compose service/image/init args missing", "Docker stopped"
- Depends on: T1

### T3 – V1 migration and schema tests
- [ ] done
- Tier: heavy – the migration and the permission triggers, a one-way change · Size: ~260 lines, 2 files
- Files: `src/main/resources/db/migration/V1__create_document_and_chunk.sql` (exactly the DDL above), `src/test/java/com/example/assistant/V1SchemaIT.java`
- Test types: integration, migration
- Tests first: `V1SchemaIT` – Flyway history and `validate`, extension version from the tag, columns and constraints, index definitions and `EXPLAIN` with `enable_seqscan = off` for each of the three indexes, `tsv` weighting and diacritics, `tsv` with `section_path` `NULL`, UUIDv7 defaults, `ingested_at` default, cascade delete, database locale
- Manual: AC4 dev loop on a clean clone (`spring-boot:run` in profile `local`, readiness UP, time to UP); output in the commit message
- Covers: AC4, AC8, AC9, AC10, AC11, AC14, AC15, edge cases "`section_path` NULL", "Croatian diacritics"
- Depends on: T2

### T4 – Permission invariants and the migration harness
- [ ] done
- Tier: heavy – proves the permission copy and CHECKs that F5 relies on · Size: ~260 lines, 3 files
- Files: `src/test/java/com/example/assistant/AllowedGroupsIT.java`, `src/test/java/com/example/assistant/MigrationHarness.java`, `src/test/java/com/example/assistant/MigrationHarnessIT.java`
- Test types: integration (security-relevant constraints), migration
- Tests first: `AllowedGroupsIT` – `chunkGetsDocumentGroupsWhenInsertedWithOthers`, `chunkGetsDocumentGroupsWhenInsertedWithout`, `directWriteToChunkGroupsIsIgnored`, `documentGroupChangeUpdatesChunksWithSameContentHash`, `sameGroupsUpdateChangesNothing`, `chunkForMissingDocumentFailsWithForeignKeyViolation`, each rejected value from AC13 with its SQLState, duplicate keys, wrong embedding dimension; `MigrationHarnessIT` – empty database to latest, target `1` plus seeded rows to latest, `validate` after both
- If a test proves the V1 DDL wrong: fix V1 in place (allowed until it is on `origin/main`, D17), add a "decided by Claude" row, and note `docker compose down -v` for local databases in the commit message
- Covers: AC12, AC13, AC16, edge cases on `allowed_groups`, missing document, wrong dimension, duplicates
- Depends on: T3

### T5 – Documentation
- [ ] done
- Tier: light – docs only · Size: ~150 lines, 5 files
- Files: `README.md` (quickstart: Docker Desktop running; `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` starts the database; `docker compose -f compose.infra.yaml up -d` alone; `docker compose port postgres 5432` for psql or the IDE; `--profile embeddings` for Ollama; integration tests need Docker, unit tests do not), `docs/runbooks/local-database.md` (new: reset with `docker compose -f compose.infra.yaml down -v` deletes all local data; Flyway checksum error after a V1 change before merge; port lookup; the `allowed_groups` triggers and why writes to `chunk.allowed_groups` are ignored; WSL memory with Ollama), `docs/spec.md` (Podatkovni model: `document` and `chunk` as built in V1 with keys, CHECKs, triggers and `ordinal`; `conversation`, `message`, `feedback` marked with the phase that adds them; `ingestion_run` noted as a gap for phase 2; new row in "Dnevnik odluka" for ADR 0008), `docs/adr/0008-persistence.md` (stays `proposed` until the PR merges, then `accepted`; note this in the PR), `.env.example` (check it matches T1), `docs/learnings.md` (anything the build learned). Not touched: `docs/user/` (nothing user-facing), AGENTS.md and `.claude/` (only through `/retro`)
- Test types: none; the reviewer checks it
- Covers: definition of done "docs updated"
- Depends on: T1–T4

Coverage: AC1 → T1 · AC2 → T1 · AC3 → T1 · AC4 → T3 · AC5 → T2 · AC6 → T2 · AC7 → T2 · AC8 → T3 · AC9 → T3 · AC10 → T3 · AC11 → T3 · AC12 → T4 · AC13 → T4 · AC14 → T3 · AC15 → T3 · AC16 → T4 · AC17 → T2 · AC18 → T2 · AC19 → T1 · AC20 → review/PR · AC21 → every task

## Quality impact

- Affects retrieval, prompts, chunking or model config? no. No query, retrieval or model code is added; there is nothing to evaluate yet. The `tsv` source (D7) and HNSW parameters (D19) are inputs to phase 2 and 3 evals, which may change them with a forward migration.
- Expected effect on metrics: none now. CI time grows by one container start (first number in the PR, AC20).

## Rollout and operations

- Feature flag / migration order / backwards compatibility: none; V1 is the first migration. Until it is on `origin/main` it may change; local databases are then reset with `down -v`.
- Monitoring and alerts: `db` in the readiness group (AC17); alerts come in phase 5.
- Rollback: revert the PR; local databases `down -v`. No deployed database exists yet.
- Runbook or support notes: `docs/runbooks/local-database.md` (T5).

## Checklist walk (playbook section 4)

- Users and UX: skipped, nothing user-facing (no UI or endpoint).
- Data: D2–D8, D11, D19; retention and backups out of scope (phase 5).
- Security and privacy: D4, D14, D16, D19 (ports, passwords, permission copy); no personal data (ADR 0006).
- Failure: readiness with `db` (D19); Compose healthcheck; fail fast without datasource config.
- Scale and performance: pool size (D20); HNSW parameters (D19); real measurement in phase 3 and 5.
- AI quality: skipped, no model or retrieval code; D7 and D19 are revisited by phase 2–3 evals.
- Cost: none (local containers only); CI time recorded (AC20).
- Observability: skipped beyond health groups; tracing is topic E.
- Rollout: section above.
- Operations: runbook (T5).
- Dependencies: Boot-managed artifacts and two images (pins above); person steps before `/build` (D16–D18); topic C's Dependabot watches `compose.infra.yaml`.

## Open questions

Must be empty before `Status: approved`.

- none
