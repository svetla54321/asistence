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

## Second and third pass (fix commits 3cb1b20..HEAD)

All fixed findings confirmed resolved by the reviewer who raised them (correctness: R1, R2, R7, R8, R12; security: R3; tests: R4, R5, R6, R7). New findings from this pass were decided by Claude under Luka Svetlečić's instruction of 2026-12-17 to do whatever it judges necessary.

| # | Group | Reviewer | Finding (file:line) | Decision | Reason (if rejected) |
| --- | --- | --- | --- | --- | --- |
| R15 | should fix | correctness | `docs/specs/002-build-skeleton.md:239`: spec still said `Embedding` toString is by content, contradicting R3 | fix | |
| R16 | note | correctness | `docs/specs/002-build-skeleton.md:306`: T4 test list named the old `bindsTokenDelayFromConfigFile` | fix | |
| R17 | note | correctness | `LlmConfigurationTest.importsTokenDelayFromConfigLlmYml`: checked only that a `config/llm.yml` source exists, not that it holds the value | fix | |
| R18 | should fix | tests | R6 evidence printed grep exit codes as hit counts for AC9 and AC15 (`1` meant no match) | fix | |
| R19 | note | tests | R1 has no test with a second provider | reject | Only `FAKE` exists; the exhaustive switches fail the compile when a provider is added, and that topic adds the test |
| R20 | note | security | `ChatResult.toString()` prints `modelId`; real model ids must not carry deployment names or account details | reject | Nothing to change now; belongs to the phase 2 provider topic |
| R21 | note | correctness | `docs/specs/002-build-skeleton.md:240`: "counts and ids only" is narrower than the code, which also prints role, usage, finish reason and latency | fix | |
