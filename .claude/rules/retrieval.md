---
paths:
  - "src/main/java/**/retrieval/**"
  - "src/main/java/**/ingestion/**"
---
- SQL details (pgvector iterative scans, HNSW, full-text config): `postgres-project` skill.
- Permission filter (`allowed_groups && :userGroups`) is part of every vector and full-text query. There is a test for each query proving a user without access gets nothing.
- Chunk size, overlap, top-k and RRF constant are config (`assistant.retrieval.*`), not constants in code.
- Any change here is a quality change: run `/eval` and put recall@5 before/after in the PR.
- Ingestion is idempotent: same `content_hash` = skip; replace a document's chunks in one transaction.
