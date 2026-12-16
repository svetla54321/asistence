---
paths:
  - "src/test/**"
---
- Unit tests: no network, no API keys, no Docker. Use `FakeChatPort` / `FakeEmbeddingPort`.
- Integration tests end in `IT`, use the shared Testcontainers Postgres (pgvector image) from `IntegrationTestBase`.
- Model HTTP behaviour (retry, timeout, fallback, malformed JSON) is tested with WireMock, not with real providers.
- Assertions with AssertJ. Test names describe behaviour: `returnsNothingForUserWithoutAccess`.
- Which test types a change needs, baselines and thresholds: `docs/process/testing-strategy.md`.
- A bug fix starts with a failing test that reproduces the bug.
