# ADR 0007 – Shape of the LLM ports and fakes inside the app

Date: 2026-12-16
Status: proposed (accepted when PR for issue #2 merges; decided by Luka Svetlečić in `/spec 2`, D5, D6, D15, D16)

## Context

ADR 0001 puts every model call behind `ChatPort` and `EmbeddingPort` in the `llm` module but does not say what they look like. Phase 1 has no real provider, yet topic D runs a request end to end and topic E starts the app in Docker Compose for a smoke suite, so the running app needs port beans without an API key. Phase 2 streams answers over SSE; the `thymeleaf-htmx` streaming reference already calls the assistant with a per-token callback on a virtual thread. Phase 4 adds tool calls, which `llm` cannot execute itself because it may not call `tools`.

## Decision

- `ChatPort` is blocking: `ChatResult call(ChatRequest)` and `ChatResult stream(ChatRequest, Consumer<ChatEvent>)`. `ChatEvent` is sealed (`Token`, `Completed`); the caller cancels by throwing from the listener. Only JDK types appear in the API.
- `ChatRequest` carries a list of messages with roles and a `PromptRef` (name, version); `ChatResult` carries text, model id, token usage, finish reason and latency. Cost in EUR and tool calls are added with the first real provider (phase 2) and with tools (phase 4) as new fields and new `ChatEvent` cases.
- `EmbeddingPort` returns one `Embedding` per input text and exposes `modelId()` and `dimension()`.
- Deterministic fakes live in `src/main` in `llm.internal.fake` and are switched on with `assistant.llm.provider=fake`. The property has no default; startup fails when it is missing, and when profile `prod` is active with the fake provider. `/actuator/info` shows the provider, and every fake answer starts with `[fake]`.

## Alternatives considered

- Reactor `Flux` for streaming – Spring AI's native type, but it puts Reactor into the public API of `assistant` and `api` and goes against the UI skill; hard to undo.
- `call()` only, streaming designed in phase 2 – smallest, but topics D and E would write against a port that changes.
- `java.util.concurrent.Flow.Publisher` or a closeable `Stream` – JDK-only, but a hand-written publisher is easy to get wrong and a forgotten `close()` leaks the HTTP stream.
- Fakes only in `src/test` – nothing extra in the jar, but the Compose smoke and phase 2 UI tests could not run the real image without a key.
- A real adapter pointed at WireMock in Compose – no fake code ships, but phase 1 has no adapter.
- Minimal records (`complete(system, user)`) or full records with cost and tool calls now – the first changes every caller later, the second designs fields with no provider to check them against.

## Consequences

- Good: the app runs end to end without keys; SSE in phase 2 wraps the listener directly; phase 4 adds a `ChatEvent` case without breaking callers; tests and the app use the same deterministic fakes.
- Bad / cost: test-like code ships in the production jar, guarded only by configuration; AGENTS.md still says the fakes live in `src/test` and must be changed through `/retro` (learnings L4).
- What would make us revisit this: the first real provider needs a shape the records cannot hold, or the fake guard fails in a deploy.
