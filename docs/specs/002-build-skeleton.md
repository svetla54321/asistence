# 002 – Build and module skeleton

Status: approved
Mode: full – new dependencies, module boundaries, public port API (fails every lite criterion in playbook section 9)
Issue: #2
Owner: Luka Svetlečić
Related: docs/phases/phase-1.md topic A, docs/spec.md §Arhitektura and §Tehnološki stack, ADR 0001, ADR 0007 (draft, this topic), docs/process/testing-strategy.md layers 1 and 3

## Problem and context

- Who is affected and what they are trying to get done: the developer and the AI builders who write every later topic; topics B–E, which build on this project; CI, which has to prove the rules; the phase 1 pilot, which needs one topic that goes through the whole workflow. No end user yet.
- What hurts today: there is no `pom.xml`, so CI is green only because it skips the build. AGENTS.md lists commands (`./mvnw -q test`, `-DskipUnitTests`, `-Peval`, `spotless:apply`, profile `local`) that do not exist. The module rules in AGENTS.md are enforced by nothing. If we do nothing, builders in B–E invent their own build, write Boot 3 coordinates and break boundaries without anyone noticing.
- Why now: phase 1, wave 1, alone. Every other topic depends on it.
- Success measure: a planted boundary violation turns the build red (in CI as well as in permanent negative tests); CI runs Spotless, unit, architecture and integration steps with none skipped or empty; topics B and C can start without touching this topic's files except dependency lines in `pom.xml` and their own config file.

## Goal

A Maven project on Java 25 and Spring Boot 4.2 with six modules whose boundaries fail the build when broken, and `ChatPort` / `EmbeddingPort` with deterministic fakes that let the app run without a real model. Guardrails that fail when they should are the real deliverable; the pom and packages are scaffolding.

## Options considered

How the build gets bootstrapped and how its versions are chosen (the main approach):

| Option | Trade-off | Reversible? | Chosen |
| --- | --- | --- | --- |
| A: pin versions in this spec from Maven Central now; T1 only confirms them on Java 25, with a fallback written here | no decision lands inside `/build`; needs a fallback for each pin | easy | ✔ |
| B: time-boxed spike as T1 that picks the versions | as the phase plan said; if the spike finds a problem, `/build` stops and asks mid-run | easy | |
| C: person generates the base from start.spring.io and commits it | trusted generator; costs the person's time, and Initializr may add the wrapper jar and defaults we do not want | easy | |
| D: builder writes the pom with no check | cheapest; high chance of Boot 3 coordinates and silent incompatibilities | easy | |

Why A won: the challenger's strongest objection was that the issue sent three decisions into the build (versions, formatter, where the fakes live), and each one would stop `/build` in the first pilot topic. All three are settled below; T1 proves them, and if a pin fails it takes the written fallback instead of asking.

How the boundary rules are proven (second main choice):

| Option | Trade-off | Reversible? | Chosen |
| --- | --- | --- | --- |
| A: one ArchUnit rule class with the dependency table, run against production code and against permanent fixture packages; Modulith `verify()` for `internal` access and cycles | one source of truth; fixtures prove our table, not only the mechanism | easy | ✔ |
| B: Modulith `allowedDependencies` in each `package-info.java` | idiomatic; fixtures need their own `package-info`, so they prove the mechanism; unclear whether an empty array means "nothing allowed" | easy | |
| C: both | strongest; two copies drift apart | easy | |
| D: one-off red CI run only | cheapest; proves it once and then rots | easy | in addition to A |

## Scope

- In:
  - version pins (below), `pom.xml` with BOMs, Enforcer, Spotless, Surefire/Failsafe split with `skipUnitTests`, an `eval` profile that fails until evals exist
  - Maven wrapper (script only, checksummed), `.gitattributes` with LF rules, exec bit on `mvnw`
  - package `com.example.assistant` with modules `api`, `assistant`, `retrieval`, `ingestion`, `llm`, `tools`
  - `ChatPort`, `EmbeddingPort` and their records in `llm`; deterministic fakes in `llm.internal.fake`, switched on by `assistant.llm.provider=fake`, refused under profile `prod`
  - `ModuleRules` (ArchUnit), `ArchitectureTest`, `ModularityTest`, permanent planted-violation fixtures, one red run on real code
  - `ApplicationContextIT` so the integration step is never empty
  - starters `webmvc` and `actuator` (`health` and `info` exposed; `info` shows the LLM provider)
  - config layout: `application.yml` declares optional per-topic imports once; `config/llm.yml`; `application-local.yml`
  - `.github/workflows/ci.yml` without the "Detect Maven project" skip step
  - README quickstart
- Out (explicitly not in this topic):
  - database, Flyway, JDBC, Docker Compose, `.env.example` (topic B)
  - Dependabot, action SHA pins, `perf/` format (topic C)
  - Spring Security, JSON endpoint, seed data, users (topic D)
  - Dockerfile, OpenTelemetry, smoke suite (topic E)
  - a `shared` module or `CurrentUser` type (deferred to topic D, D7)
  - real model providers and any Spring AI code in `src/main` (phase 2)
  - cost (EUR) and tool-call fields on the ports (phase 2 and 4, D15)
  - Spring Modulith runtime (D18)
  - repo settings: the person turns on required checks and secret scanning (D4); not code

## Version pins

Checked on Maven Central on 2026-12-16. GA only, Maven Central only.

| Artifact | Pin | Fallback if T1 shows it does not work on Java 25 |
| --- | --- | --- |
| `spring-boot-starter-parent` | 4.2.0 (Framework 7.1.0, Testcontainers 2.0.5, JUnit 6.1.3, Mockito 5.24.0) | 4.1.3 |
| `spring-ai-bom` | 2.1.0 (built on Framework 7.1.0) | 2.0.3 (with Boot 4.1.3) |
| `spring-modulith-bom` | 2.2.0 | 2.1.3 (with Boot 4.1.3) |
| `archunit-junit5` | 1.5.1 | none: stop and ask |
| `spotless-maven-plugin` | 3.12.0 | 3.11.0 |
| formatter | palantir-java-format 2.103.0 | google-java-format 1.37.0 (D12) |
| Maven (wrapper distribution) | 3.10.3 | none (Maven 4 is RC only) |
| `maven-wrapper-distribution` | 3.3.4, type `only-script` | none |

The fallbacks are taken together: if Boot 4.2.0 fails, use Boot 4.1.3, Spring AI 2.0.3 and Modulith 2.1.3. T1 records which set was used in the "T1 outcome" line under the task. Anything not covered by a fallback stops the build and goes to the person.

## Assumptions

| Assumption | How we check it | If wrong |
| --- | --- | --- |
| The pinned set compiles and runs on Temurin 25 | T1: `./mvnw -B verify` on the dev machine and in CI | take the fallback set |
| palantir-java-format handles Java 25 syntax (record patterns, unnamed `_`, flexible constructor bodies) and is idempotent | T1: `spotless:apply` twice on a sample class gives no diff | google-java-format (D12) |
| ArchUnit 1.5.1 reads Java 25 class files (version 69) | T5: production scan asserts more than 0 imported classes | stop and ask (no fallback) |
| Modulith excludes test classes and fixture packages outside `com.example.assistant` | T5/T6: module-set assertion | move fixtures to a separate source set |
| The stop hook (600 s) does not time out once `~/.m2` is warm | T1 runs the first `./mvnw -B test` itself, before any stop | note in learnings; person runs it by hand |
| `optional:` config imports load when the file exists and are silent when it does not | T4: binding test for `config/llm.yml` | list imports without `optional:` as files appear |
| `CLAUDE_PROJECT_DIR` points to this worktree, so the hooks read this spec | first edit under `src/` in `/build` | run `/build` from a checkout of this branch |

## Risks (pre-mortem)

It is six months later and this topic caused trouble. Most likely reasons:

| Risk | Likelihood | Impact | Mitigation or "accepted by <name>" |
| --- | --- | --- | --- |
| Boundary tests pass on nothing: ArchUnit imports 0 classes, `allowEmptyShould` is added, a module is empty, or Modulith does not check direction | high | high: done-when 2 looks met but is not | `failOnEmptyShould` stays on (no `archunit.properties` override, no `allowEmptyShould`, AC9); production scan asserts classes were imported; empty-module list must match reality (AC6); permanent negative fixtures (AC8); direction is checked by `ModuleRules`, not Modulith |
| `mvnw` committed as CRLF or `100644` from Windows (`core.autocrlf=true`) | high | CI broken | `.gitattributes` `* text=auto eol=lf`, renormalize commit, `git add --chmod=+x mvnw` (AC4) |
| Fakes answer in production | low | high | no default for `assistant.llm.provider`; startup fails with `prod` + `fake`; `/actuator/info` and every fake answer say `fake` (AC10, AC11, AC12) |
| Versions do not fit Java 25 or each other; builders write Boot 3 coordinates | med | med | pins and fallbacks above; Enforcer `bannedDependencies` for Boot 3 / Testcontainers 1 names; `requireReleaseDeps` for SNAPSHOT (D20); `requireNoRepositories` (AC5) |
| A red CI is merged because no check is required | med | high | the person makes `CI` and `Process checks` required before PR #2 merges (D4, AC17) |
| Supply chain: wrapper or Maven download tampered | low | high | script-only wrapper, `distributionSha256Sum` computed after checking Central's `.sha512` (AC4) |
| Integration or eval step is green because it ran nothing | med | med | `ApplicationContextIT` with `failIfNoTests`; `-Peval` fails until an `*EvalIT` exists (AC2, AC3) |
| Port shape is wrong for SSE (phase 2) or tool calls (phase 4) | med | med | listener API matches the `thymeleaf-htmx` streaming reference; sealed `ChatEvent` takes new cases without breaking callers; only fakes implement the ports, so changes are cheap until phase 2 |

## Acceptance criteria

- [ ] AC1: Given a clean clone on Linux (CI), when `./mvnw -q -B spotless:check` and `./mvnw -q -B test` run, then both pass; `test` runs unit tests, `ArchitectureTest` and `ModularityTest`.
- [ ] AC2: `./mvnw -q -B verify -DskipUnitTests` runs Failsafe with at least `ApplicationContextIT` and runs no Surefire test; Failsafe has `failIfNoTests` set, and `skipUnitTests` is wired to Surefire only.
- [ ] AC3: `./mvnw -B verify -Peval` fails with a "no tests" error while no `*EvalIT` class exists; the profile runs only `*EvalIT`.
- [ ] AC4: `git ls-files -s mvnw` shows `100755`; `git ls-files --eol mvnw` shows `i/lf`; `.mvn/wrapper/maven-wrapper.properties` has `distributionType=only-script`, a Maven 3.10.3 `distributionUrl` on `repo.maven.apache.org` and a `distributionSha256Sum`; no `maven-wrapper.jar` is committed.
- [ ] AC5: the pom has no `<repositories>` or `<pluginRepositories>`; Enforcer runs `requireJavaVersion [25,)`, `requireMavenVersion [3.9,)`, `requireNoRepositories`, `requirePluginVersions` and `bannedDependencies` for `org.springframework.boot:spring-boot-starter-web`, `junit:junit`, `org.projectlombok:lombok`, `org.testcontainers:postgresql`, and `requireReleaseDeps` (no SNAPSHOT dependencies; M/RC versions are not enforced, D20). Adding `spring-boot-starter-web` makes `./mvnw validate` fail (checked once in T1, not committed).
- [ ] AC6: `ArchitectureTest` imports production classes of `com.example.assistant` (count > 0, tests excluded), all `ModuleRules` pass, and the declared list of modules allowed to be empty in phase 1 equals exactly the modules that have no classes (a module that gets classes must be removed from the list, or the test fails).
- [ ] AC7: `ModularityTest` runs `ApplicationModules.of(AssistantApplication.class).verify()` and writes the Modulith documentation to `target/`; the detected module names are a subset of the six, and `llm` is among them.
- [ ] AC8: for each fixture case under `com.example.archfixtures` (retrieval → assistant, access to another module's `internal`, Spring AI type outside `llm`, any module → `api`, `llm` → `retrieval`, a cycle between two modules), `ModuleRules` applied to that fixture root reports at least one violation that names the offending class; for the `internal` fixture, Modulith `verify()` throws `Violations` too.
- [ ] AC9: `git grep -n allowEmptyShould` finds nothing, and there is no `archunit.properties` that changes `failOnEmptyShould`.
- [ ] AC10: Given `assistant.llm.provider=fake`, when the application context starts, then the `ChatPort` and `EmbeddingPort` beans are the fakes, and `GET /actuator/info` returns `llm.provider = fake` with the fake model ids.
- [ ] AC11: Given no `assistant.llm.provider`, startup fails with a message that names the property. Given profile `prod` and provider `fake`, startup fails with a message that says fakes are not allowed in `prod`.
- [ ] AC12: `FakeChatPort`: the same request gives the same text; the text starts with `[fake]` and contains the last USER message and the prompt ref; `stream` emits `Token` events in order whose concatenation equals the text of the single, final `Completed` event; if the listener throws, the stream stops and that exception reaches the caller; `call` returns the same text as `stream`.
- [ ] AC13: `FakeEmbeddingPort`: the same text gives an equal vector (also across platforms: UTF-8 bytes, Croatian diacritics); different texts give different vectors; `dimension()` is 1024 and every vector has length 1024 and L2 norm 1 ± 1e-6; an empty input list gives an empty list.
- [ ] AC14: `.github/workflows/ci.yml` has no "Detect Maven project" step and no `if: steps.mvn…` conditions; the PR's CI run shows the format, unit and integration steps executed.
- [ ] AC15: no class under `src/main` imports `org.springframework.ai`; `./mvnw dependency:tree -Dscope=runtime` lists no `org.springframework.ai` artifact; `spring-ai-commons` is in test scope.
- [ ] AC16: the branch has a commit that plants a violation in real code and the commit right after that reverts it; locally `./mvnw test` is red on the first and green on the second, with the red output's tail in the revert commit message; in `/review` the CI run on the planted commit is red and the run after the revert is green (links in the PR description).
- [ ] AC17 (person): before PR #2 merges, `gh api repos/{owner}/{repo}/rules/branches/main` lists `CI` and `Process checks` as required status checks, and secret scanning with push protection and Dependabot alerts are on.
- [ ] AC18: `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` starts the app with provider `fake`, and `GET /actuator/health` returns `UP` (a test starts the context with profile `local`; the command is run once by hand and its output goes in the PR).
- [ ] AC19: `application.yml` declares `spring.config.import` for `optional:classpath:config/llm.yml`, `config/db.yml`, `config/security.yml` and `config/observability.yml`; a test proves that a property set in `config/llm.yml` binds to `LlmProperties`.
- [ ] `./mvnw -q test` passes (incl. ModularityTest, ArchitectureTest)

## Edge cases

Each one gets a test.

- `ChatRequest` with an empty message list, a null message, or a blank `PromptRef` name or version < 1 → `IllegalArgumentException` / `NullPointerException` from the compact constructor (T2).
- `TokenUsage` with negative counts → rejected (T2).
- Message list passed to `ChatRequest` is changed afterwards → the request is unchanged (defensive copy, T2).
- `Embedding` vector array changed by the caller after creation or after `vector()` → the record is unchanged; `equals` compares contents (T2).
- Listener throws on the first token → no further events, exception propagates (T3).
- Fake token delay of 0 (default) and a positive delay → same events; the positive delay is not asserted on time, only on order (T3).
- `embed` with a blank string → a valid normalized vector, same every time (T3).
- Text with Croatian diacritics (`čćžšđ`) → the same vector on every platform (explicit UTF-8, T3).
- Provider property missing; `prod` + `fake` (T4).
- A module listed as "empty in phase 1" gains a class → `ArchitectureTest` fails (T5).
- Fixture packages are not picked up by the production scan or by Modulith (T5/T6).

## Decisions

All answers by Luka Svetlečić on 2026-12-16 during `/spec 2`.

| # | Question | Options considered | Chosen | By, date |
| --- | --- | --- | --- | --- |
| D1 | Planning mode | full / lite | Full: new dependencies, module boundaries, port API | Luka Svetlečić, 2026-12-16 |
| D2 | When versions and formatter are settled | pin now, T1 confirms with written fallback / spike as T1 that decides / person generates from Initializr | Pin now; T1 confirms; fallbacks in "Version pins" | Luka Svetlečić, 2026-12-16 |
| D3 | Spring AI in phase 1 | BOM + `spring-ai-commons` in test scope / leave out, stub class for the rule / leave out, rule untested | BOM 2.1.0 imported; `spring-ai-commons` test scope only, so the planted violation uses a real class | Luka Svetlečić, 2026-12-16 |
| D4 | Required status checks and secret scanning on the repo | person before A merges / with topic C / end of phase | Person turns them on before PR #2 merges (AC17) | Luka Svetlečić, 2026-12-16 |
| D5 | Where the fakes live | `src/main` behind a property with guards / `src/test` only / real adapter against WireMock | `src/main` in `llm.internal.fake`, on with `assistant.llm.provider=fake` (no default), refused under `prod`, provider shown in `/actuator/info`. Programmable test helpers go in `src/test/.../llm/fake/` when a test first needs scripted answers (expected in topic D). Needs an AGENTS.md change through `/retro` (learnings L4); until then this spec is the exception | Luka Svetlečić, 2026-12-16 |
| D6 | How `ChatPort` streams | blocking listener with sealed events / `call()` only now / Reactor `Flux` / `Flow.Publisher` | Blocking: `call(ChatRequest)` and `stream(ChatRequest, Consumer<ChatEvent>)`; sealed `ChatEvent` = `Token`, `Completed`; cancel by throwing from the listener; JDK types only | Luka Svetlečić, 2026-12-16 |
| D7 | `shared` module for `CurrentUser` | defer to topic D / `shared` now with ADR / never, groups as parameters | Deferred to topic D's `/spec`, the first consumer | Luka Svetlečić, 2026-12-16 |
| D8 | Where the module dependency table lives | one ArchUnit class / Modulith `allowedDependencies` / both | One ArchUnit class `ModuleRules`; Modulith `verify()` for `internal` and cycles plus docs | Luka Svetlečić, 2026-12-16 |
| D9 | How planted violations are proven | permanent fixtures + one red run / fixtures only / one red run only | Permanent fixture tests plus one red run on real code | Luka Svetlečić, 2026-12-16 |
| D10 | `eval` profile before evals exist | fails until evals exist / empty / absent | Runs only `*EvalIT` with `failIfNoTests`, so it fails loudly until phase 2 | Luka Svetlečić, 2026-12-16 |
| D11 | Integration step with no database yet | `ApplicationContextIT` / accept an empty step until topic B | `ApplicationContextIT` with `failIfNoTests` | Luka Svetlečić, 2026-12-16 |
| D12 | Formatter | palantir, fallback google / google, fallback palantir / Eclipse JDT | palantir-java-format 2.103.0; if it fails Java 25 in T1, google-java-format 1.37.0 without asking | Luka Svetlečić, 2026-12-16 |
| D13 | Config layout | imports declared once in `application.yml` / one `application.yml` / custom `EnvironmentPostProcessor` | `application.yml` imports `optional:classpath:config/{llm,db,security,observability}.yml`; each topic fills its own file; defaults in `@ConfigurationProperties` records; binding test | Luka Svetlečić, 2026-12-16 |
| D14 | How `mvnw` is created (no local Maven) | builder downloads the wrapper from Maven Central / person installs Maven / person takes it from Initializr | Builder downloads `maven-wrapper-distribution` 3.3.4 from Maven Central, checks it against Central's checksum, commits the scripts only (`only-script`) with `distributionSha256Sum` for Maven 3.10.3 | Luka Svetlečić, 2026-12-16 |
| D15 | How rich the port records are now | medium / minimal / full incl. cost and tool calls | Medium: messages with roles, `PromptRef`, result with text, model id, token usage, finish reason, latency; `EmbeddingPort` with `modelId()` and `dimension()`. Cost and tool calls come with a real provider | Luka Svetlečić, 2026-12-16 |
| D16 | Fake behaviour | deterministic with `[fake]` marker / deterministic without marker / fixed answer and zero vector | Deterministic, answers start with `[fake]`, configurable per-token delay; embeddings from a hash, normalized, 1024 dimensions | Luka Svetlečić, 2026-12-16 |
| D17 | Starters in topic A | `webmvc` + `actuator` / core only / plus validation | `spring-boot-starter-webmvc` and `-actuator`, web exposure `health,info` only | Luka Svetlečić, 2026-12-16 |
| D18 | Spring Modulith scope | test only / runtime core too | `spring-modulith-starter-test` only | Luka Svetlečić, 2026-12-16 |
| D19 | How the one red run reaches CI (`/build` does not push) | push planted commit in `/review`, then the revert / local evidence only | Builder makes the commit pair with local evidence; in `/review`, with the person's OK, the planted commit is pushed first as a draft PR (CI red), then the revert (CI green) | Luka Svetlečić, 2026-12-16 |
| D20 | How pre-release versions are kept out (found in T1: in Enforcer 3.6.3 the `*:*:*-SNAPSHOT`, `*-M*`, `*-RC*` patterns in `bannedDependencies` ban every dependency) | `requireReleaseDeps` only / plus a CI script that checks M/RC / drop the ban | Keep the four named bans; `requireReleaseDeps` for SNAPSHOT; M/RC not enforced (`requireNoRepositories` already keeps out the Spring milestone repo); AC5 amended | Luka Svetlečić, 2026-12-16 (during `/build`) |

Defaults taken without a separate question because the spec, an ADR or the coding skills already settle them: virtual threads on (`spring.threads.virtual.enabled: true`, docs/spec.md stack table); constructor injection, records, JSpecify `@NullMarked` per package (java25-spring-boot); package-private internals; test names describe behaviour (rules/tests.md).

## Design notes

- Modules touched: all six packages are created; only `llm` has classes in this topic. `api`, `assistant`, `retrieval`, `ingestion`, `tools` have only `package-info.java` and are on the "empty in phase 1" list in `ArchitectureTest`.
- New cross-module dependency? no. The dependency table below is AGENTS.md "Module boundaries" written as code.
- ADR: `docs/adr/0007-llm-ports-and-fakes.md` (draft) records D5, D6, D15, D16. It does not amend ADR 0001 (D7 deferred).

Layout:

```
src/main/java/com/example/assistant/
  AssistantApplication.java
  api/package-info.java            assistant/package-info.java
  retrieval/package-info.java      ingestion/package-info.java
  tools/package-info.java
  llm/
    package-info.java
    ChatPort.java  ChatRequest.java  ChatMessage.java  Role.java  PromptRef.java
    ChatEvent.java (sealed: Token, Completed)  ChatResult.java  TokenUsage.java  FinishReason.java
    EmbeddingPort.java  Embedding.java
    internal/
      LlmProperties.java  LlmConfiguration.java  LlmInfoContributor.java
      fake/FakeChatPort.java  fake/FakeEmbeddingPort.java
src/main/resources/
  application.yml  application-local.yml  config/llm.yml
src/test/java/com/example/assistant/
  ArchitectureTest.java  ModularityTest.java  ModuleRules.java  ApplicationContextIT.java
  llm/...Test.java  llm/internal/...Test.java
src/test/java/com/example/archfixtures/<case>/...   (outside the scanned root)
```

Module dependency table for `ModuleRules.forRoot(String root)`:

| Module | May depend on | Must not be used by |
| --- | --- | --- |
| `api` | `assistant`, `ingestion` | everyone |
| `assistant` | `retrieval`, `llm`, `tools` | everyone except `api` |
| `retrieval` | `llm` | |
| `ingestion` | `llm` | |
| `llm` | none | |
| `tools` | none | |

If `ModuleRules` uses `layeredArchitecture()`, the modules on the "empty in phase 1" list are declared with `optionalLayer(...)` from that same list, so empty layers are allowed only where `ArchitectureTest` also checks that they really are empty. Never `allowEmptyShould` (AC9).

Plus, in every root: no access from one module into another module's `..internal..` package; `org.springframework.ai..` only from `llm.internal..`; no cycles between modules (`slices().matching(root + ".(*)..")`). JDK, Spring, JSpecify and other libraries are allowed everywhere except as stated.

Port shapes (public types in `com.example.assistant.llm`, all records validate in the compact constructor and copy lists):

```java
public interface ChatPort {
    ChatResult call(ChatRequest request);
    ChatResult stream(ChatRequest request, Consumer<ChatEvent> listener); // blocking; listener throws to cancel
}
public record ChatRequest(List<ChatMessage> messages, PromptRef prompt) {}
public record ChatMessage(Role role, String content) {}
public enum Role { SYSTEM, USER, ASSISTANT }
public record PromptRef(String name, int version) {}
public sealed interface ChatEvent { record Token(String text) implements ChatEvent {} record Completed(ChatResult result) implements ChatEvent {} }
public record ChatResult(String text, String modelId, TokenUsage usage, FinishReason finishReason, Duration latency) {}
public record TokenUsage(int inputTokens, int outputTokens) {}
public enum FinishReason { STOP, LENGTH }
public interface EmbeddingPort { List<Embedding> embed(List<String> texts); String modelId(); int dimension(); }
public record Embedding(float[] vector) {} // defensive copies, equals/hashCode by content; toString shows the dimension only (review R3)
// ChatMessage, ChatRequest, ChatResult and ChatEvent.Token override toString with metadata only (counts, ids, role, usage), never content (review R3)
```

Fakes:
- `FakeChatPort`: model id `fake-chat-v1`. Text = `[fake] ` + the last USER message + ` (prompt <name> v<version>, <n> messages)`. Tokens = the text split on single spaces, emitted in order, then one `Completed`. Usage = word counts of the input messages and of the text. Latency measured with an injected `Clock`. Delay per token from `assistant.llm.fake.token-delay` (default `0ms`), using `Thread.sleep` on the caller's (virtual) thread; interrupt is restored and turned into an exception.
- `FakeEmbeddingPort`: model id `fake-embedding-v1`, dimension 1024. Vector = 1024 values from a `SplittableRandom` seeded from the first 8 bytes of SHA-256 of the UTF-8 text, then L2-normalized.

Configuration:
- `application.yml` (owned by this topic): `spring.application.name`, `spring.threads.virtual.enabled: true`, `spring.config.import` (D13), `management.endpoints.web.exposure.include: health,info`, `management.info.env.enabled: false`.
- `config/llm.yml`: `assistant.llm.fake.token-delay: 0ms` and other `assistant.llm.*` defaults; no provider.
- `application-local.yml`: `assistant.llm.provider: fake`.
- `LlmProperties` = `@ConfigurationProperties("assistant.llm")` record: `Provider provider` (enum with one value `FAKE` in phase 1), nested `Fake(Duration tokenDelay)`. There is no validation starter (D17), so the compact constructor rejects a null provider with a message naming `assistant.llm.provider`.
- `prod` guard: `LlmConfiguration` fails startup when the active profiles include `prod` and the provider is `FAKE`.
- Config keys added: `assistant.llm.provider`, `assistant.llm.fake.token-delay`.
- DB migration: none.

Build:
- Surefire: excludes `**/*IT.java`, `<skip>${skipUnitTests}</skip>` (default `false`), Mockito as `-javaagent` per the java25-spring-boot testing reference.
- Failsafe: includes `**/*IT.java`, excludes `**/*EvalIT.java`, `failIfNoTests` true. Profile `eval`: sets `skipUnitTests=true`, Failsafe includes only `**/*EvalIT.java`, `failIfNoTests` true.
- Spotless: palantir-java-format, `removeUnusedImports`, `lineEndings` `UNIX`; not bound to a lifecycle phase, because CI runs `spotless:check` as its own step and the stop hook runs `spotless:apply`.
- Compiler: release 25, `-parameters`, `-Xlint:all` (warnings do not fail the build).

## Tasks

One task = one reviewable commit (aim for under ~300 changed lines; generated wrapper scripts not counted). The build stays green after every task.
`/build` runs each task in a fresh builder of its tier (`docs/process/model-routing.md`), commits it and ticks its box, without check-ins. It stops only for a decision that is not in the table above.

### T1 – Build bootstrap and version check
- [x] done
- Tier: heavy – bootstrap and supply chain; first contact with unverified versions on Java 25, cause of any failure unknown (pre-mortem #4) · Size: ~220 lines, 7 files (+ generated `mvnw`, `mvnw.cmd`)
- Files: `.gitattributes` (add `* text=auto eol=lf`, `*.cmd text eol=crlf`, `*.jar binary`; keep the existing lines), then one `git add --renormalize .`; `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`; `pom.xml`; `src/main/java/com/example/assistant/AssistantApplication.java`; `src/main/resources/application.yml`; `src/test/java/com/example/assistant/ApplicationContextIT.java`; `.github/workflows/ci.yml` (remove the "Detect Maven project" step and every `if: steps.mvn.outputs.present == 'true'`)
- Steps the builder follows:
  1. Download `org/apache/maven/wrapper/maven-wrapper-distribution/3.3.4/maven-wrapper-distribution-3.3.4-bin.zip` from `https://repo1.maven.org/maven2/` into the scratchpad, verify it against the `.sha512` (or `.sha1`) file next to it on Central, unpack it outside the repo and copy only `mvnw`, `mvnw.cmd`. Write `maven-wrapper.properties` with `distributionType=only-script` and the Maven 3.10.3 `distributionUrl`; compute `distributionSha256Sum` from the Maven zip after checking it against Central's `.sha512`.
  2. `git add --chmod=+x mvnw`.
  3. Write the pom per "Version pins" and "Build"; run `./mvnw -B verify` once in the foreground with a long timeout so `~/.m2` is warm before the stop hook runs.
  4. Check the formatter: run `spotless:apply` twice on a throwaway class that uses a record pattern, unnamed `_` and a flexible constructor body; no diff on the second run. Delete the class. If it fails, switch to google-java-format 1.37.0 (D12).
  5. Check the Enforcer once: add `spring-boot-starter-web`, see `./mvnw validate` fail, remove it.
  6. If any pin fails, take the fallback set from "Version pins" and write it in the "T1 outcome" line below.
- Test types: build verification; integration (`ApplicationContextIT`: context starts, no Docker)
- Tests first: `ApplicationContextIT.contextStarts`
- Covers: AC1 (partly), AC2, AC3, AC4, AC5, AC14
- Depends on: –
- T1 outcome: pinned set used, no fallback: Spring Boot 4.2.0, Spring AI BOM 2.1.0, Spring Modulith BOM 2.2.0, Spotless 3.12.0 with palantir-java-format 2.103.0 (Java 25 syntax OK, idempotent), Maven 3.10.3 via wrapper 3.3.4 `only-script` (from `-only-script.zip`; the `-bin.zip` holds the jar variant). Extra: `maven-site-plugin` 3.22.0 pinned in `pluginManagement` (the default Maven 3.10.3 uses) for `requirePluginVersions`; pre-release ban per D20.

### T2 – LLM port types
- [x] done
- Tier: standard – records with validation and two interfaces, one module, known pattern · Size: ~220 lines, 14 files
- Files: `src/main/java/com/example/assistant/llm/` (`package-info.java` with `@NullMarked`, `ChatPort`, `ChatRequest`, `ChatMessage`, `Role`, `PromptRef`, `ChatEvent`, `ChatResult`, `TokenUsage`, `FinishReason`, `EmbeddingPort`, `Embedding`); `src/test/java/com/example/assistant/llm/ChatRequestTest.java`, `EmbeddingTest.java`, `TokenUsageTest.java`
- Test types: unit
- Tests first: `rejectsEmptyMessageList`, `rejectsPromptVersionBelowOne`, `rejectsBlankPromptName`, `copiesMessagesDefensively`, `rejectsNegativeTokenCounts`, `embeddingIsNotChangedByCallerArray`, `embeddingsWithSameValuesAreEqual`
- Covers: edge cases on records; port shapes for AC10, AC12, AC13
- Depends on: T1

### T3 – Deterministic fakes
- [x] done
- Tier: standard – plain logic with tests, one module · Size: ~250 lines, 4 files
- Files: `src/main/java/com/example/assistant/llm/internal/fake/FakeChatPort.java`, `FakeEmbeddingPort.java` (plain classes, no Spring annotations; wired in T4); `src/test/java/com/example/assistant/llm/internal/fake/FakeChatPortTest.java`, `FakeEmbeddingPortTest.java`
- Test types: unit
- Tests first: `sameRequestGivesSameAnswer`, `answerStartsWithFakeMarkerAndQuotesLastUserMessage`, `tokensConcatenateToCompletedText`, `completedIsLastAndOnlyOnce`, `listenerExceptionStopsStreamAndPropagates`, `callAndStreamGiveSameText`, `sameTextGivesEqualVector`, `differentTextsGiveDifferentVectors`, `vectorsHave1024DimensionsAndUnitNorm`, `diacriticsGiveStableVector` (compare against a vector prefix recorded in the test), `emptyInputGivesEmptyList`, `blankTextGivesValidVector`
- Covers: AC12, AC13
- Depends on: T2

### T4 – Wiring, provider guard and info
- [x] done
- Tier: standard – Spring configuration and context tests, one module · Size: ~200 lines, 8 files
- Files: `src/main/java/com/example/assistant/llm/internal/LlmProperties.java`, `LlmConfiguration.java`, `LlmInfoContributor.java`; `src/main/resources/config/llm.yml`, `application-local.yml`; `application.yml` (imports, actuator exposure, virtual threads); `pom.xml` (`spring-boot-starter-webmvc`, `spring-boot-starter-actuator` and their test starters); `src/test/java/com/example/assistant/llm/internal/LlmConfigurationTest.java` (`ApplicationContextRunner`); `ApplicationContextIT` (extend)
- Test types: unit (context runner), integration (`ApplicationContextIT`, random port)
- Tests first: `failsWithoutProvider`, `failsWithFakeProviderUnderProdProfile`, `wiresFakesWhenProviderIsFake`, `importsTokenDelayFromConfigLlmYml` (renamed in review R7), `infoShowsFakeProvider` (IT, `GET /actuator/info`), `localProfileStartsWithFakeAndHealthIsUp` (IT)
- Covers: AC10, AC11, AC18, AC19
- Depends on: T3

### T5 – Module packages and boundary rules
- [x] done
- Tier: heavy – cross-module design; the rules are what the whole phase relies on, and a rule that passes on nothing is the top risk · Size: ~230 lines, 9 files
- Files: `src/main/java/com/example/assistant/{api,assistant,retrieval,ingestion,tools}/package-info.java` (`@NullMarked`, one-line Javadoc with the module's role from AGENTS.md); `pom.xml` (`archunit-junit5` 1.5.1, `spring-modulith-starter-test`, `spring-ai-commons` test scope); `src/test/java/com/example/assistant/ModuleRules.java`, `ArchitectureTest.java`, `ModularityTest.java`
- Test types: architecture
- Tests first: `importsProductionClasses` (count > 0, `ImportOption.DoNotIncludeTests`), `modulesRespectDependencyTable`, `noAccessToOtherModulesInternals`, `springAiOnlyInsideLlmInternal`, `modulesAreFreeOfCycles`, `emptyModuleListMatchesReality`, `modulithVerifies`, `writesModuleDocumentation`
- Covers: AC1, AC6, AC7, AC9, AC15
- Depends on: T4

### T6 – Planted violation fixtures
- [x] done
- Tier: standard – test fixtures following T5's rule object, clear pattern · Size: ~260 lines, ~16 small files
- Files: `src/test/java/com/example/archfixtures/<case>/<module>/*.java` for the six cases in AC8 (each case is its own mini root with only the modules it needs; the Spring AI case imports a real class from `spring-ai-commons`); `src/test/java/com/example/assistant/ModuleRulesFixtureTest.java`
- Test types: architecture (negative)
- Tests first: `reportsRetrievalCallingAssistant`, `reportsAccessToOtherModulesInternal`, `reportsSpringAiOutsideLlm`, `reportsCallIntoApi`, `reportsLlmCallingRetrieval`, `reportsCycle`, `modulithReportsInternalAccess`; each asserts the violation text names the fixture class (AssertJ on `EvaluationResult` / `Violations`), none uses `@Disabled`
- Covers: AC8, edge case "fixtures not picked up by the production scan"
- Depends on: T5

### T7 – One red run on real code
- [x] done
- Tier: light – two mechanical commits and a command · Size: ~15 lines, 1 file added then removed
- Files: `src/main/java/com/example/assistant/retrieval/PlantedViolation.java` (references `com.example.assistant.llm.internal.fake.FakeEmbeddingPort`)
- Steps: commit `002: planted boundary violation (reverted in the next commit)`; run `./mvnw -B test` and confirm it fails in `ArchitectureTest` and `ModularityTest`; `git revert --no-edit HEAD`, then amend the revert message (not the planted commit) to add the last ~30 lines of the red output; run `./mvnw -B test` green. The empty-module list does not change (the planted class is reverted). Tick the box in the spec in a separate commit after the revert.
- Test types: architecture (existing tests, red then green)
- Tests first: none new
- Covers: AC16 (local part; the CI part happens in `/review`, D19)
- Depends on: T6

### T8 – Documentation
- [x] done
- Tier: light – docs only · Size: small
- Files: `README.md` (new: what the project is in two lines; prerequisites: Temurin 25, Docker Desktop with WSL2, Git with `core.longpaths true`, `gh`, `jq`, Python 3 as `py -3` on Windows; the commands from AGENTS.md that now work; `assistant.llm.provider` and profile `local`; the first build downloads Maven and dependencies and takes several minutes; module layout in one table; link to docs/spec.md and AGENTS.md); `docs/adr/0007-llm-ports-and-fakes.md` (status stays `proposed` until the PR merges, then `accepted` – note this in the PR); `docs/learnings.md` (T1 outcome if a fallback was taken). Not touched: `.env.example` (topic B creates it), `docs/runbooks/`, `docs/user/` (nothing user-facing), `docs/spec.md` (no requirement changed), AGENTS.md (changes only through `/retro`, see learnings L4)
- Test types: none; the reviewer checks it
- Covers: definition of done "docs updated"
- Depends on: all other tasks

Coverage: AC1 → T1, T5 · AC2 → T1 · AC3 → T1 · AC4 → T1 · AC5 → T1 · AC6 → T5 · AC7 → T5 · AC8 → T6 · AC9 → T5 · AC10 → T4 · AC11 → T4 · AC12 → T3 · AC13 → T3 · AC14 → T1 · AC15 → T5 · AC16 → T7 (+ `/review`) · AC17 → person before merge · AC18 → T4 · AC19 → T4

Checklist walk (playbook section 4): covered – data (none), security (fake guard, supply chain, required checks), failure (missing provider, prod guard, empty test steps), observability (`/actuator/info` provider; tracing is topic E), cost (none: no model calls; pilot time logged in the pilot notebook), rollout and operations (below), dependencies (Maven Central only, pins). Skipped as not relevant: users and UX (no UI or endpoint), AI quality (no model; `-Peval` fails honestly until phase 2), scale and performance (first build time and CI wall time are recorded in the PR as raw numbers; thresholds come with `perf/` in topics C and E).

## Quality impact

- Affects retrieval, prompts, chunking or model config? no. No eval run.
- Expected effect on metrics: none. First raw numbers for the pilot: cold `./mvnw -B verify` time on the dev machine and CI wall time of the PR run, both in the PR description.

## Rollout and operations

- Feature flag / migration order / backwards compatibility: none; first code in the repo.
- Order in release: `/review` → push planted commit as draft PR (CI red) → push the rest (CI green) → person turns on required checks and secret scanning (AC17) → person merges. Topics B and C start from `main` after the merge.
- Monitoring and alerts: none yet (topic E).
- Rollback: revert the merge commit; CI falls back to failing instead of skipping, which is the intended state.
- Runbook or support notes: README quickstart only.

## Open questions

Must be empty before `Status: approved`.

- none
