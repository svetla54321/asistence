---
paths:
  - "src/main/resources/db/migration/**"
  - "src/main/java/**/*Repository*.java"
  - "src/main/java/**/retrieval/**"
---
- Load the `postgres-project` skill (and through it `supabase-postgres-best-practices`) before writing or reviewing SQL here.
- Filtered vector search: iterative scan settings inside a read-only transaction, and a test that a narrow-permission user still gets k results.
- `create index concurrently` only in its own non-transactional migration.
