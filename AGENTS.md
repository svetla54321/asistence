# AGENTS.md

Internal AI assistant for documentation and support. Java 25, Spring Boot 4, Spring AI 2.x,
PostgreSQL + pgvector. Full spec: `docs/spec.md`. Architecture decisions: `docs/adr/`.

## Commands

- Start local infra (Postgres + pgvector, Ollama): `docker compose up -d`
- Build + unit tests (fast, no network, no API keys): `./mvnw -q test`
- One test class: `./mvnw -q test -Dtest=HybridRetrieverTest`
- Integration tests (Testcontainers, needs Docker): `./mvnw -q verify -DskipUnitTests`
- Format: `./mvnw -q spotless:apply`
- Evals (calls real models, costs money, ask first): `./mvnw -q verify -Peval`
- Run app locally: `./mvnw spring-boot:run -Dspring-boot.run.profiles=local`

## Module boundaries

Package root: `com.example.assistant`. Modules are top-level packages, checked by
`ModularityTest` (Spring Modulith) and `ArchitectureTest` (ArchUnit). A broken boundary fails the build.

- `api` → may call `assistant`, `ingestion`. Nothing else calls `api`.
- `assistant` → may call `retrieval`, `llm`, `tools` through their public interfaces only.
- `retrieval`, `ingestion` → may call `llm` (embeddings). Never call `assistant`.
- `llm` → the only module that imports `org.springframework.ai.*`. Exposes `ChatPort` and `EmbeddingPort`.
- `tools` → read-only calls to internal services. Every tool checks the caller's permissions first.
- Internal classes of a module live in its `internal` subpackage and are not used from outside.

If a task seems to need a new cross-module dependency, stop and propose it instead of adding it.

## Conventions

- Prompts live in `src/main/resources/prompts/<name>/v<N>.st`. Never edit a released version;
  copy to `v<N+1>`, switch the config, run evals. Prompt text is never inlined in Java.
- Unit tests never call a real model. Use the fakes in `src/test/java/.../llm/fake/`.
  HTTP-level model behaviour (retry, timeout, bad JSON) is tested with WireMock.
- Every model call goes through `llm` so tokens, cost and the trace are recorded. No direct
  `ChatClient` or HTTP calls to model providers elsewhere.
- Document access is filtered by `allowed_groups` inside the SQL query, never after retrieval.
- New DB changes = new Flyway file `V<next>__<what>.sql`. Applied migrations are never edited.
- Records for DTOs and value objects; no Lombok.

## Gotchas

- Full-text search uses the `simple` config, so Croatian words are not stemmed. Do not "fix" this
  without measuring retrieval with evals first.
- The embedding model and vector dimension are fixed per index (`embedding_model` column).
  Changing the embedding model means re-ingesting everything, not a code change.
- `src/test/resources/eval/` is the eval dataset. Add cases, do not edit or delete existing ones
  without saying why in the PR.

## Decisions: who decides

The person decides in planning; Claude decides during development and asks only about high-impact decisions.

- **Planning** (`/phase`, `/idea`, `/spec`, `/retro`): the person decides every real decision, as in
  `docs/process/planning-playbook.md`. This is where the questions belong. Ask enough here that build and
  review need almost none.
- **Development** (build, review and its fixes, bug fixes, refactors, CI, docs): decide yourself, record it,
  and keep going. Stop and ask the person only for a **high-impact decision**:
  - a new runtime dependency, library, provider or paid service;
  - module boundaries, the data model, or a migration that changes or deletes existing data;
  - security, permissions or document access (`allowed_groups`);
  - behaviour users see or a public API that the spec does not describe;
  - scope: dropping or postponing an acceptance criterion, or adding work outside the spec;
  - anything that costs money (evals, paid APIs), infrastructure and deploy, or deleting data;
  - anything else that is hard to undo, or that the person would likely change after seeing the PR at a
    cost of more than about a day of work.
- A high-impact question has 2–4 options, the trade-off of each in one line, and your recommendation first and why.
  Record the answer in the spec's Decisions table, or in an ADR if it is architectural.
- Everything else is Claude's call: choices inside the spec's intent, test design, which review findings to
  fix, wording, local design. Choose what fits the spec, the ADRs and the skills best, and record it with a
  one-line reason (spec Decisions table "decided by Claude" during the build, the review record during
  review). The person sees it in the PR and can overrule it there.
- If you cannot ask (CI, headless or scheduled run), do not make a high-impact decision. Leave the question in
  the PR or issue and stop that part of the work.
- Choices inside the conventions and coding skills (names, local structure, which test helper) are not decisions.
  Follow the skills, and don't record them.

## Coding skills

- Java code follows the `java25-spring-boot` skill; Python code (scripts, eval tooling) follows `python-secure-modern`.
- Web UI (Thymeleaf templates, htmx 4, SSE streaming, Tailwind v4, UI tests) follows `thymeleaf-htmx`; its look follows `ui-design`.
- SQL, migrations, repositories and pgvector follow `postgres-project`, which builds on the vendored `supabase-postgres-best-practices` (upstream, pinned, not edited; see its `UPSTREAM.md`).
- Load the matching skill before writing or reviewing code.
- Where a skill and this file, an ADR or a spec disagree (for example package layout: here modules are top-level packages with an `internal` subpackage), the project files win.

## How work flows

- Work is tracked in GitHub: phase = milestone, topic = issue, task = a section of the topic's spec.
- Each task has a tier (light / standard / heavy) chosen in `/spec`; `/build` runs it on the matching builder (`docs/process/model-routing.md`).
- Planning (`/phase`, `/idea`, `/spec`) follows `docs/process/planning-playbook.md`: broad view, at least three options per real decision, many questions in rounds, pre-mortem. It is the most important step and is never rushed.
- Phases come from `docs/spec.md`; `/phase <n>` splits one into topics and records the plan in `docs/phases/`.
- One topic = one issue = one spec (`docs/specs/<issue number>-<name>.md`) = one branch (`feat/<issue number>-<name>`) = one PR that closes the issue. Topics in the same wave run in parallel in separate worktrees; tasks inside a topic run in order on its branch.
- A person takes part in planning (`/idea`, `/spec`) and in release (`/review`, merge). Implementation in between runs without check-ins, except for high-impact decisions (see above).
- Specs live in `docs/specs/` (copy `_TEMPLATE.md`): acceptance criteria, all decisions with who decided them, and small ordered tasks. The spec is the single source of detail; the issue only links to it.
- Code without an approved spec only for bug fixes and small refactors.
- Decisions that change module boundaries, the data model or a provider get an ADR in `docs/adr/`.
- Everything is committed on the feature branch, created by `/spec`: the spec and decisions (planning), the code (build), and the review decisions in `docs/reviews/` (release). Commits, pushes of a feature, fix, chore or plan branch, and opening its PR never need approval: when the work is done and green locally, push and open the PR, then report the link. Only a person merges, and nothing is pushed to `main`.
- Before review, a topic branch is rebased onto the latest `main`. Code is reviewed by an agent in a separate context that did not write it, then by CI, then by a person. Only a person merges.

## Learning loop

- Any step may append to `docs/learnings.md` (mistakes a rule would have prevented, missed decisions, wrong task sizes, traps, good patterns). That needs no approval.
- Skills, agents, rules, `AGENTS.md`, `CLAUDE.md` and `docs/process/` change only through `/retro`, after the person approves each change. Hooks and `.claude/settings.json` are changed by a person only.

## Automatic checks

- Hook `require-approved-spec.sh`: code under `src/` changes only on `feat/<NNN>-…` with an approved spec, or on `fix/…` / `chore/…`; never on `main`.
- CI `process.yml` (`scripts/ci/check-process.sh`): no deleted or disabled tests and no fewer assertions; topic spec approved with no open questions, all tasks done, `Mode:` set, a `Documentation` task present; review record present; no htmx 2 syntax, no `th:utext` outside `SafeHtml`, no inline scripts; setup files consistent (`scripts/check-setup.py`). A person can override with the label `process-override` plus a `Process override: <reason>` line in the PR description.
- `scripts/metrics.py` builds `docs/metrics/topics.csv` for `/retro`.

## Definition of done

- `./mvnw -q test` passes, including `ModularityTest` and `ArchitectureTest`.
- Each change has at least the test types `docs/process/testing-strategy.md` requires for its kind; speed, quality and cost stay within the baseline thresholds there.
- Changes to prompts, retrieval, chunking or model config include eval results
  (before vs after) in the PR description.
- Show the command you ran and its output as evidence, not just "tests pass".
- Docs updated in the same PR (the spec's `Documentation` task): `README.md`, `.env.example`, `docs/runbooks/`, `docs/user/`, `docs/spec.md`, ADR status, whichever the change affects.
