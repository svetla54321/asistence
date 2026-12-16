---
name: postgres-project
description: "Project rules for PostgreSQL in this repo: pgvector (HNSW, filtered vector search with the permission filter, iterative scans), hybrid full-text + vector retrieval, Flyway migrations, JDBC/HikariCP from Spring, Croatian text search, data safety. Load it, together with supabase-postgres-best-practices, before writing or reviewing any SQL, migration, repository, index or retrieval query. Where the two disagree, this skill wins."
---

# PostgreSQL in this project

General Postgres rules come from the vendored `supabase-postgres-best-practices` skill (read its rule files by prefix: `query-`, `schema-`, `lock-`, `data-`, `monitor-`). This skill adds what is specific to this project and overrides the general one where they disagree.

Sources: PostgreSQL documentation (current), pgvector README and CHANGELOG, Flyway documentation, HikariCP wiki. Check versions before relying on a version-specific feature.

## Stack facts

- PostgreSQL with the `vector` extension (pgvector 0.8.x; 0.8.0 introduced iterative index scans; 0.8.2 fixed a buffer overflow in parallel HNSW builds, CVE-2026-3172, so use 0.8.2 or later).
- Access from Spring through JDBC (`JdbcClient` / Spring Data JDBC or JPA as decided in ADRs), pooled by HikariCP. No separate PgBouncer unless an ADR adds one.
- Schema changes only through Flyway versioned migrations in `src/main/resources/db/migration`.
- Tables: `document`, `chunk` (embedding `vector(1024)`, `tsv tsvector`, `allowed_groups text[]`), `conversation`, `message`, `feedback`.

## 1. Permission filter is non-negotiable

- Every query that returns document or chunk content filters by the caller's groups inside SQL: `allowed_groups && :userGroups` (array overlap). Never filter after fetching.
- Index it: `create index chunk_allowed_groups_idx on chunk using gin (allowed_groups);`
- Empty `userGroups` returns nothing; the repository checks this before querying.
- Row-level security is a possible second layer (defense in depth). Adding it is an architectural decision: ask, and record an ADR. Supabase-style RLS examples that use `auth.uid()` do not apply here.

## 2. Filtered vector search (the trap)

With an HNSW index, Postgres scans the index first and applies `WHERE` afterwards. With the default `hnsw.ef_search = 40`, a filter that keeps 10 % of rows leaves about 4 results, so users with few groups silently get fewer and worse chunks.

Rules:
- Set iterative scans for the vector query, inside the same transaction:

```sql
set local hnsw.iterative_scan = relaxed_order;   -- or strict_order when exact order matters
set local hnsw.ef_search = 100;                   -- tune with evals, not by guess
-- optional ceiling, default 20000:
-- set local hnsw.max_scan_tuples = 20000;
select id, document_id, content, embedding <=> :query as distance
from chunk
where allowed_groups && :userGroups
order by embedding <=> :query
limit :k;
```

- With `relaxed_order`, re-sort the final candidates by distance in a materialized CTE or in Java before fusion.
- `set local` only works inside a transaction: run the vector query in a read-only transaction (`@Transactional(readOnly = true)` or an explicit transaction in `JdbcClient` code).
- Test it: an integration test with a user who sees only a small share of chunks must still get `k` results when `k` matching chunks exist.
- Distance operator must match the index operator class: cosine distance `<=>` with `vector_cosine_ops`. Normalise embeddings consistently.

## 3. HNSW index

```sql
create index chunk_embedding_hnsw_idx on chunk
  using hnsw (embedding vector_cosine_ops)
  with (m = 16, ef_construction = 64);
```

- Build with `create index concurrently` on a table that already has data (see migrations below).
- Builds are memory-hungry: raise `maintenance_work_mem` for the build session if it spills to disk; on the free 12 GB server keep it modest.
- Changing the embedding model or dimension means a new column or table and a full re-embed, never an in-place change. That is an ADR.

## 4. Full-text half of hybrid search

- `tsv tsvector generated always as (to_tsvector('simple', coalesce(title,'') || ' ' || content)) stored` with a GIN index.
- `simple` config, because Postgres ships no Croatian stemmer; exact codes and names matter more than stemming here. Changing it (unaccent, a Croatian dictionary) is a decision backed by eval numbers.
- Use `websearch_to_tsquery('simple', :q)` for user input: it never throws on odd syntax, unlike `to_tsquery`.
- Rank with `ts_rank_cd`; fusion with the vector list happens in Java (RRF), not in SQL.

## 5. Flyway migrations

- Never edit an applied migration (a hook blocks it). Fix forward with a new version.
- One concern per migration; name `V<n>__<verb>_<object>.sql`.
- `create index concurrently` cannot run inside a transaction. Put it in its own migration with a script config file next to it (`V<n>__<name>.sql.conf` containing `executeInTransaction=false`; check the script-config format in the docs of the Flyway version in use), and nothing else in that migration.
- Expand, then contract: add a nullable column → backfill in batches → add the constraint as `not valid` → `validate constraint` in a later migration → only then drop old columns.
- Long backfills do not belong in Flyway: write an idempotent batch job instead.
- Idempotent `do $$ ... $$` blocks from the general skill are not needed for Flyway versioned migrations (they run once); use them only for repeatable migrations.
- Every migration is tested on an empty database and on the previous schema with data (Testcontainers).

## 6. Data types and keys

- Keys: `bigint generated always as identity`. If an ID is exposed outside the system, decide on UUIDv7 in an ADR. Postgres 18 ships `uuidv7()` built in; otherwise an extension or app-side generation is needed. Check the server version first.
- `timestamptz` everywhere, stored in UTC.
- `text`, not `varchar(n)`, unless a real limit exists; enforce limits with `check` constraints.
- Lowercase `snake_case` identifiers; no quoted names.

## 7. From Java

- Always bind parameters; never build SQL with string concatenation, including `order by` and `limit` values (whitelist them).
- Arrays: bind `text[]` with `connection.createArrayOf("text", ...)` or the JDBC template support for arrays; vectors with the pgvector Java type or a `?::vector` cast of a properly formatted string.
- HikariCP: start with a small pool (about `2 × CPU cores`, e.g. 4–6 on the free 2-core server). Virtual threads do not make the database faster: more threads than connections just wait in the pool. Set `connection-timeout` so callers fail fast.
- Short transactions: never call the model or another HTTP service inside a database transaction.
- Batch inserts of chunks (`batchUpdate` or multi-row insert), never one round trip per chunk.
- Statement timeout for user-facing queries (`set local statement_timeout = '3s'` or a pool-level default).

## 8. Data safety

- Personal data is masked before it is stored in `message` if the spec says so; retention and deletion follow the spec's decisions.
- Never log full SQL parameter values for content tables.
- Backups: a daily `pg_dump` to storage outside the server is part of deployment, with a tested restore.

## 9. Review checklist

- [ ] Permission filter in SQL on every content query, with a GIN index on `allowed_groups`
- [ ] Vector query uses iterative scan settings inside a transaction, and a test proves `k` results for a narrow user
- [ ] Operator `<=>` matches `vector_cosine_ops`
- [ ] `websearch_to_tsquery` for user text
- [ ] Migration: new file only; concurrent index in its own non-transactional migration; expand/contract for breaking changes
- [ ] Foreign keys indexed (general skill `schema-foreign-key-indexes`)
- [ ] Bound parameters only; no model or HTTP call inside a transaction
- [ ] `EXPLAIN (analyze, buffers)` checked for new or changed hot queries, plan noted in the PR
