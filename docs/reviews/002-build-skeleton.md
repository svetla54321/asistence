# 002 – Build and module skeleton – review

Spec: docs/specs/002-build-skeleton.md
Branch: feat/002-build-skeleton
Reviewers: correctness-reviewer, security-reviewer, test-reviewer (parallel, separate contexts)
Decided by: Luka Svetlečić, 2026-12-17 (accepted the proposed fix / reject split as a whole)
Cost: unknown (Team plan, usage shows only account-wide limit percentages, no per-topic amount)

| # | Group | Reviewer | Finding (file:line) | Decision | Reason (if rejected) |
| --- | --- | --- | --- | --- | --- |
| R1 | should fix | correctness | `LlmConfiguration.java:40-48`: only `chatPort` switches on the provider; `embeddingPort()` always returns the fake, `llmInfoContributor` hard-codes `FakeChatPort.MODEL_ID` and takes an unused `ChatPort` | fix | |
| R2 | should fix | correctness | `LlmConfiguration.java:27-31`: `llm.internal` publishes an app-wide `Clock` bean with `@ConditionalOnMissingBean` in a plain `@Configuration` (order-dependent) | fix | |
| R3 | should fix | security | `ChatMessage.java:6`, `ChatRequest.java:7`, `ChatResult.java:7`, `Embedding.java:30`: default record `toString()` prints message content, answer text and the whole vector, so one log line leaks user text and group-restricted chunks | fix | |
| R4 | should fix | tests | `ModuleRulesFixtureTest.java`: only negative fixtures; nothing proves the allowed edges (`assistant → retrieval/llm/tools`, `api → assistant/ingestion`, `retrieval/ingestion → llm`) pass | fix | |
| R5 | should fix | tests | `ModuleRulesFixtureTest.java` `assertReported`: matches short names (`"Caller"`, `"Port"`) that can appear in unrelated text; assert the fully qualified class | fix | |
| R6 | should fix | tests | AC3, AC4, AC5, AC9, AC15 and the T1 manual checks have no test or CI step | fix | Fixed by recording the manual evidence in the PR description, no new test (proposed cheaper option, accepted) |
| R7 | should fix | tests, correctness | `LlmConfigurationTest.java:46-55` (AC19): `config/llm.yml` sets `0ms`, equal to the record default, so the bound value alone does not prove the file was imported | fix | |
| R8 | should fix | correctness | `archfixtures/internalaccess/llm.internal/Hidden.java`: folder name with a dot does not match package `...llm.internal` | fix | |
| R9 | note | security | `LlmConfiguration.java:21`: the fake guard matches only the exact profile `prod` (`production`, `PROD` would pass) | reject | Design chosen in D5; an allow-list belongs to the deploy topic in phase 5 |
| R10 | note | security | `application.yml:14-18`: `/actuator/info` is anonymous and shows provider and model ids | reject | No security until topic D, nothing deployable yet; topic D keeps only `health` anonymous |
| R11 | note | security | Supply chain sound; GitHub Actions pinned by tag, not SHA | reject | Not a problem; SHA pins are already planned for topic C |
| R12 | note | correctness | `docs/learnings.md` L8 gives the revert as `d813ced`; the revert on the branch is `2b198ee` | fix | |
| R13 | note | correctness | `FakeChatPort.java:70`: a request with no USER message gives a double space and an empty `Token("")` | reject | Not covered by the spec and harmless; the concatenation still matches |
| R14 | note | tests | No weakened tests, fakes used everywhere, no eval cases needed | reject | Confirmation, nothing to change |
