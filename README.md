# Internal AI assistant

An internal assistant for documentation and support: it answers questions from our own documents and says "I don't know" when the documents do not hold the answer. Java 25, Spring Boot 4.2, PostgreSQL with pgvector (from topic B on).

Full requirements: [docs/spec.md](docs/spec.md). Working rules for people and AI agents: [AGENTS.md](AGENTS.md). Architecture decisions: [docs/adr/](docs/adr/).

## Prerequisites

- Temurin JDK 25
- Docker Desktop with WSL2 (needed for Testcontainers and Compose from topic B on)
- Git with `core.longpaths true` (Windows: `git config --global core.longpaths true`)
- `gh` (GitHub CLI) and `jq`
- Python 3; on Windows run it as `py -3` (`python3` may resolve to the Microsoft Store alias)

The first build downloads Maven and all dependencies and takes several minutes. Later builds are much faster.

## Quickstart

```sh
./mvnw -q spotless:apply          # format the code
./mvnw -q test                    # unit tests, ArchitectureTest and ModularityTest (no Docker, no network calls to models)
./mvnw -q verify -DskipUnitTests  # integration tests (*IT), Failsafe
./mvnw -q verify -Peval           # evals: calls real models and costs money; fails until the first *EvalIT exists
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Check that the app is up:

```sh
curl http://localhost:8080/actuator/health   # {"status":"UP"}
curl http://localhost:8080/actuator/info     # shows llm.provider = fake
```

Always use the wrapper (`./mvnw`, `mvnw.cmd`); do not install Maven yourself. The wrapper scripts are committed with LF line endings.

## Configuration

- `assistant.llm.provider` selects the model provider. It has no default: the app does not start without it.
  - `fake` runs deterministic fakes (answers start with `[fake]`, embeddings come from a hash). Profile `local` sets it.
  - Profile `prod` with `fake` refuses to start.
- `assistant.llm.fake.token-delay` (default `0ms`) adds a delay per streamed token in the fake.
- `application.yml` imports `config/llm.yml`, `config/db.yml`, `config/security.yml` and `config/observability.yml` as optional files; each topic fills its own file.

## Module layout

All code is in `com.example.assistant`. Each top-level package is a module; the rules are in `ModuleRules` and are checked by `ArchitectureTest` and `ModularityTest`. A broken boundary fails the build.

| Module | Role | May call | Status in phase 1 |
| --- | --- | --- | --- |
| `api` | HTTP entry points (web, JSON) | `assistant`, `ingestion` | empty |
| `assistant` | question answering flow | `retrieval`, `llm`, `tools` | empty |
| `retrieval` | document search with the permission filter | `llm` | empty |
| `ingestion` | loading and chunking documents | `llm` | empty |
| `llm` | model ports `ChatPort`, `EmbeddingPort`, fakes; the only module that uses Spring AI | none | ports, fakes, config |
| `tools` | read-only calls to internal services | none | empty |

Internal classes live in an `internal` subpackage and are not used from other modules.

## More

- Layers of tests and their budgets: [docs/process/testing-strategy.md](docs/process/testing-strategy.md)
- Planning and build workflow: [docs/process/planning-playbook.md](docs/process/planning-playbook.md)
- Phase 1 plan: [docs/phases/](docs/phases/)
