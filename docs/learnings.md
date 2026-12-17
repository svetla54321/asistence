# Learnings

Append-only log of things learned while planning, building, reviewing or running evals. Any step may add an entry without asking; nothing here changes a rule by itself. `/retro` turns entries into proposed changes, and a person decides.

Add an entry when you notice:
- a mistake that a rule, a checklist item or a test would have prevented
- a decision that `/spec` should have found but the build or review had to ask
- a task whose tier or size was wrong (escalation, split, much smaller than planned)
- a pattern or command that worked well and should become the default
- a trap: a tool, library or environment behaviour that cost time
- a slow, flaky or noisy test or gate

Format (newest at the bottom):

```
### L<n> – <short title>
- Date / step / scope: YYYY-MM-DD / plan | build | review | eval | ci / spec or phase
- What happened:
- Evidence: commit, file:line, review finding, CI run
- Suggested change: file + what to change
- Status: open | applied (<file>, retro <date>) | rejected (<reason>)
```

<!-- entries start below -->

### L1 – Risk advisor misread repo protection
- Date / step / scope: 2026-12-16 / plan / phase 1
- What happened: `risk-planner` reported `main` as unprotected and the Claude review as failing on every PR. It only checked the classic branch protection endpoint (404), while the repo uses a ruleset, and it did not see that both Claude workflows were disabled by hand. One question to the person was asked on that wrong premise and had to be asked again.
- Evidence: `gh api repos/{owner}/{repo}/rulesets` shows ruleset `main` active; `gh workflow list --all` shows both Claude workflows `disabled_manually`; docs/phases/phase-1.md P12
- Suggested change: `.claude/agents/risk-planner.md`: check rulesets (`/rules/branches/main`) and workflow state (`gh workflow list --all`) before reporting protection or CI findings; `/phase` step A: read the pilot notebook / setup notes when they exist
- Status: open

### L2 – Answer needing a rule change was rejected one question later
- Date / step / scope: 2026-12-16 / plan / phase 1
- What happened: the person chose a real package name, then did not approve the AGENTS.md change that the name required, so the name stayed `com.example.assistant` after a third question. The first question did not say that a new name means a rule-file change through /retro.
- Evidence: docs/phases/phase-1.md P13
- Suggested change: `.claude/skills/phase/SKILL.md` and `spec/SKILL.md`: when an option needs a change to AGENTS.md, rules or skills, say so in the option description
- Status: open

### L3 – git autocrlf and missing python3 on the Windows dev machine
- Date / step / scope: 2026-12-16 / plan / phase 1
- What happened: `core.autocrlf=true` converts files to CRLF in the working copy ("LF will be replaced by CRLF"), which is the trap for `mvnw` the advisors predicted. `python3` resolves to the Microsoft Store alias, so `scripts/check-setup.py` cannot run locally; it only runs in CI.
- Evidence: commit 669d929 output; `python3 scripts/check-setup.py`
- Suggested change: topic #2 adds `.gitattributes` rules (`* text=auto eol=lf`, `mvnw` with exec bit); README quickstart and `docs/process/pilot-run.md` "Before you start" mention Python 3 (`py -3` on Windows)
- Status: open

### L4 – Fakes move to src/main; three rule texts now disagree with spec 002
- Date / step / scope: 2026-12-16 / plan / spec 002
- What happened: the person decided (spec 002, D5) that the deterministic fakes live in `src/main` in `llm.internal.fake`, behind `assistant.llm.provider=fake`, because topics D and E run the app without a model key. Rule texts still say otherwise, and they may only change through `/retro`.
- Evidence: docs/specs/002-build-skeleton.md D5, D13; docs/adr/0007-llm-ports-and-fakes.md
- Suggested change: `AGENTS.md` "Unit tests never call a real model": fakes are in `llm.internal.fake` (main) with programmable helpers in `src/test/.../llm/fake/`; `.claude/agents/test-reviewer.md` item 3 the same; `.claude/rules/llm-module.md`: price tables live in `config/llm.yml`, not `application.yml`
- Status: open

### L5 – Advisors agreed on the main gaps; the challenger's "settle it in /spec" saved a stop in /build
- Date / step / scope: 2026-12-16 / plan / spec 002
- What happened: the phase plan left versions and the formatter to a spike inside `/build` and the fake location to `/spec`. The challenger pointed out that every one of these would stop `/build`. Versions were checked on Maven Central during `/spec` and pinned with written fallbacks, so the build has no open choice. All four advisors independently flagged boundary tests passing on nothing (empty modules, `allowEmptyShould`, 0 imported classes) and empty CI steps.
- Evidence: docs/specs/002-build-skeleton.md "Version pins", D2, D10, D11
- Suggested change: `.claude/skills/phase/SKILL.md`: a topic's "`/spec` must settle" list should never hand a choice to `/build` ("from the spike"); prefer a fallback written in the spec. `.claude/skills/spec/SKILL.md`: check registries for current versions during planning when a topic adds dependencies
- Status: open

### L6 – Enforcer cannot ban pre-release versions with version wildcards; wrapper zip name in spec was the jar variant
- Date / step / scope: 2026-12-16 / build / spec 002 T1
- What happened: AC5 asks for `bannedDependencies` excludes `*:*:*-SNAPSHOT`, `*:*:*-M*`, `*:*:*-RC*`. Each of them alone marks all 54 dependencies as banned (Enforcer 3.6.3): when the wildcard does not match, the matcher falls back to reading the version as a soft requirement "this version or higher", and `*-…` sorts below every real version. The build stopped for a decision. Also, T1 step 1 names `maven-wrapper-distribution-3.3.4-bin.zip`, which holds the jar-based `mvnw` and `maven-wrapper.jar`; the `only-script` scripts are in `-only-script.zip` (Central has `.sha1`, no `.sha512`, for both).
- Evidence: `./mvnw -B validate` with only one of the three patterns: 54 "banned via the exclude/include list" lines each; without them validate passes; `requireReleaseDeps` passes on the same tree; decided as D20 in spec 002
- Suggested change: `.claude/skills/spec/SKILL.md` (dependency checklist): do not specify Enforcer version wildcards for pre-release bans; use `requireReleaseDeps` for SNAPSHOT and a separate check for M/RC; name the exact Central artifact (classifier) for downloads
- Status: open

### L7 – One rule over the whole root avoids failOnEmptyShould on empty modules
- Date / step / scope: 2026-12-16 / build / spec 002 T5
- What happened: per-module ArchUnit rules (`noClasses().that().resideInAPackage(root + ".retrieval..")`) fail with "failed to check any classes" while a module is empty, which tempts `allowEmptyShould` or `optionalLayer`. `ModuleRules` instead applies one custom `ArchCondition` to every class under the root and checks each dependency against the table (`Map<module, allowed modules>`), so it stays non-empty as long as the root has a class, needs no per-root empty list, and works unchanged on small fixture roots. Spring Modulith 2.2 also detects modules that contain only an annotated `package-info` (it writes docs for all six).
- Evidence: src/test/java/com/example/assistant/ModuleRules.java; temporary planted classes (retrieval → `llm.internal`, tools → `llm`) made the internal rule, the table rule, the empty-module check and Modulith `verify()` fail as expected, and were deleted before the commit
- Suggested change: `.claude/skills/java25-spring-boot/references/architecture.md` §8: add the "one condition over the root with a dependency table" pattern for module tables with modules that may be empty
- Status: open

### L8 – Maven output pasted into a commit message needs ASCII; the red run is expected to be red
- Date / step / scope: 2026-12-16 / build / spec 002 T7
- What happened: `git revert` with a Maven tail in the message printed "commit message did not conform to UTF-8": the Windows console wrote the Modulith "Violations" line in a non-UTF-8 encoding (a replacement character). Replacing non-printable bytes with `?` (`LC_ALL=C sed`) before `git commit --amend -F` fixed it. The planted commit is red on purpose (AC16), so `/build` must not treat the step as a failed task; the red run and the green revert are both expected.
- Evidence: T7 commits 57100d7 (planted, red 45 tests, 2 failures, 1 error) and 2b198ee (revert, green 45 tests); the message warning on the first revert
- Suggested change: `.claude/skills/build/SKILL.md` (or `docs/process/`): for a planted-violation task, sanitize captured output before committing it, and mark the planted commit as expected-red
- Status: open

### L9 – Records on a port API printed user content in toString
- Date / step / scope: 2026-12-17 / review / spec 002 (R3)
- What happened: `ChatMessage`, `ChatRequest`, `ChatResult`, `ChatEvent.Token` and `Embedding` kept the default record `toString()`, which prints message text, answers and the whole vector. Nothing failed, but from phase 2 these carry user questions and group-restricted chunks, and one `log.warn("{}", request)` would copy them out of the `allowed_groups` filter. Only the security reviewer caught it; the spec and the java skill ("keep secrets out of toString") did not make it a task.
- Evidence: review finding R3, fix commit "002 review: fix R3 port records do not print content", `PortRecordsToStringTest`
- Suggested change: `.claude/rules/llm-module.md` (or a new rule for DTOs that carry user text or document content): such records override `toString()` with counts and ids only, and a test asserts the content is absent; add "what does toString print?" to the security part of the `/spec` checklist for new public records
- Status: open

### L10 – Guardrail tests need a positive case too
- Date / step / scope: 2026-12-17 / review / spec 002 (R4, R7)
- What happened: the module-rule fixtures were all negative, so a dependency table that is too strict would pass every test while most modules are empty (it would hit topics B–D first). Same shape in AC19: the test read a config value that equals the record default, so it would pass without the file. Both were green tests that could not fail for the reason they exist.
- Evidence: review findings R4 and R7; fix commits "fix R4 prove the allowed module edges pass" (checked by removing `assistant -> tools` from the table: red) and "fix R7 make the AC19 test prove the import"
- Suggested change: `docs/process/testing-strategy.md` (architecture and config layers): every guardrail has a "must pass" case next to the "must fail" cases, and a config-binding test uses a non-default value or checks the property source; add "could this test pass if the feature were missing?" to the test-reviewer checklist
- Status: open

### L11 – One-off manual checks in a task leave no proof
- Date / step / scope: 2026-12-17 / review / spec 002 (R6)
- What happened: AC3, AC4, AC5, AC9 and AC15 were checked once in T1 ("checked once, not committed"), but the T1 commit message recorded none of the output, so `/review` had to rerun them (eval profile, dependency tree, a temporary `spring-boot-starter-web`) to build the PR evidence. A later pom edit can still weaken them silently.
- Evidence: review finding R6; T1 commit 325392d message has no command output
- Suggested change: `.claude/skills/spec/SKILL.md`: an AC proven by a manual check names where its output goes (task commit message or PR description) and the builder pastes it there; `/spec` weighs a cheap static guard test (pom content, absent files) against manual proof for config-only ACs
- Status: open

### L12 – Commit hashes in learnings go stale after a rebase
- Date / step / scope: 2026-12-17 / review / spec 002 (R12)
- What happened: L8 named the revert as `d813ced`, but the branch has `2b198ee`; the hash was written before the commits were rewritten.
- Evidence: review finding R12, fix commit "fix R12 revert hash in learnings L8"
- Suggested change: `.claude/skills/build/SKILL.md`: write commit hashes into learnings only after the last rewrite of those commits, or refer to commits by subject
- Status: open

### L13 – Smaller review findings a rule would have caught
- Date / step / scope: 2026-12-17 / review / spec 002 (R1, R2, R5, R8)
- What happened: R1, only `chatPort` switched on the provider while `embeddingPort` and the info contributor hard-coded the fake, so a second provider would leave embeddings fake without a compile error. R2, `@ConditionalOnMissingBean` was used in a plain `@Configuration` to publish an app-wide `Clock` from `llm.internal`; it is only reliable in auto-configuration. R5, negative tests matched short class names ("Caller", "Port"). R8, a fixture folder was literally named `llm.internal`.
- Evidence: review findings R1, R2, R5, R8 and their fix commits
- Suggested change: `.claude/skills/java25-spring-boot/references/spring-boot.md`: `@ConditionalOnMissingBean` only in auto-configuration, and a module does not publish shared infrastructure beans from `internal`; spec template for provider wiring: every port bean and every reported model id comes from one exhaustive switch on the provider; test-reviewer checklist: assert fully qualified names in violation messages; folder = package path for test sources
- Status: open

### L14 – CI requires ticked acceptance criteria, but no skill says who ticks them
- Date / step / scope: 2026-12-17 / review / spec 002
- What happened: `scripts/ci/check-process.sh` fails on any `- [ ]` in an approved spec, and the template's acceptance criteria are checkboxes. `/build` ticks only the task boxes, and `/review` does not mention the AC boxes, so the branch would have failed "Process checks" on its first push. `/review` ticked them after collecting the proof. The local run of the same script also fails on Windows because `python3` is only the Microsoft Store alias, so the setup-consistency step cannot be checked before CI.
- Evidence: local `bash scripts/ci/check-process.sh` → "has unchecked tasks"; commit "002 review: tick acceptance criteria proven in review"
- Suggested change: `.claude/skills/review/SKILL.md` step 1 or 10: tick each AC when its proof is in the AC → proof table (or narrow `check-process.sh` to task boxes under `## Tasks`); README prerequisites: a real Python 3 on PATH as `python3`, not only `py -3`, or call the script through `py -3` on Windows
- Status: open

### L15 – "Javadoc on public API" produced comments that repeat the name
- Date / step / scope: 2026-12-17 / chore / spec 002 code
- What happened: builders followed the `java25-spring-boot` rule "Javadoc on public API" literally, so every record and port method in `llm` got a line such as `/** Returns the full answer. */` or `/** Token counts of one call. */`. Luka found them pointless. 16 of them were removed or cut down to the part that states a contract, a constraint or a reason.
- Evidence: commit "chore: drop comments that only repeat the name"
- Suggested change: `.claude/skills/java25-spring-boot/SKILL.md` (Working modes, Generating code): "Javadoc only where it says what the signature cannot: ordering, units, null or empty semantics, side effects, exceptions, thread safety; a comment explains why, a constraint or a trap, never what"; add "comment repeats the name" to the correctness or test reviewer checklist
- Status: applied 2026-12-17 at Luka's request (java25-spring-boot SKILL.md and effective-java.md, python-secure-modern, correctness-reviewer)

### L16 – Guards block files the plan asks for
- Date / step / scope: 2026-12-17 / plan / spec 003
- What happened: the phase plan gives topic B `.env.example` and V1, but `protect-paths.sh` and the deny rules in `.claude/settings.json` match `.env.*`, so Claude can neither write nor read `.env.example`; and the hook treats any tracked migration as applied, so V1 cannot be fixed on its own branch after a review finding. The docker allow rules from the phase plan's "Before wave 1" were also not added. Found by the risk advisor and the challenger, not by `/phase`.
- Evidence: `.claude/hooks/protect-paths.sh` (`.env|.env.*` case, `git ls-files --error-unmatch` for migrations); `.claude/settings.json` deny `Read(/.env.*)`, `Edit(/.env.*)`; docs/specs/003-database-infra.md D16–D18
- Suggested change: `.claude/skills/phase/SKILL.md`: for every file a topic will create, check it against the hooks and the settings deny rules; `/phase` final step checks with `gh api` / settings that "Before wave 1" items are done (see pilot notebook)
- Status: open

### L17 – Image pins in a phase plan go stale before the topic starts
- Date / step / scope: 2026-12-17 / plan / spec 003
- What happened: the phase plan pinned `pgvector/pgvector:0.8.2-pg18` one day earlier; Docker Hub already had 0.8.3–0.8.7 (HNSW vacuum corruption fixes) and 1.0.0. Only the architecture advisor checked the registry.
- Evidence: Docker Hub tags list on 2026-12-17; docs/specs/003-database-infra.md D9
- Suggested change: `.claude/skills/spec/SKILL.md` (and the architecture-planner brief): check every image and dependency pin against the registry and the changelog during `/spec`, even when the phase plan names one
- Status: open
