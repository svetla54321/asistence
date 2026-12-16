# ADR 0001 – Modular monolith with LLM behind ports

Date: 2026-12-15
Status: accepted

## Context

One small team builds the assistant. Model providers, embedding models and vector stores change fast, and most AI-coded changes must stay inside clear boundaries.

## Decision

One Spring Boot application split into modules (`api`, `assistant`, `retrieval`, `llm`, `tools`, `ingestion`), checked by Spring Modulith and ArchUnit tests. Only `llm` depends on Spring AI; everyone else uses `ChatPort` and `EmbeddingPort`.

## Alternatives considered

- Microservices – deploy and ops cost too high for one team and an MVP.
- Spring AI used directly everywhere – faster start, but model changes, cost tracking and testing spread across the codebase.

## Consequences

- Good: one deploy; model swap and fakes in tests are a config change; boundaries are enforced by the build.
- Bad / cost: a thin adapter layer to maintain in `llm`.
- Revisit if: ingestion load needs to scale independently of the API.
