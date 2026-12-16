# ADR 0005 – Free model providers for chat, fallback and evaluation

Date: 2026-12-16
Status: accepted (decided by Luka: "use the free option you judge best")

## Context

The project must cost nothing while it runs on synthetic data (ADR 0006). The free server (ADR 0004) has 2 Arm cores, too slow for a local chat model. The architecture already hides providers behind `ChatPort` and `EmbeddingPort` (ADR 0001), so a provider is a configuration choice.

Free tiers as checked on 2026-12-16 (they change often; check again when configuring):
- Mistral API free mode: about 1 request per second, 500,000 tokens per minute and about 1 billion tokens per month per model; data may be used for training unless you opt out in the Admin panel (Privacy); EU (Paris) hosting.
- Gemini API free tier: Gemini 3.8 / 3.6 Flash only 20 requests per day; Gemini 3.5 / 3.1 Flash-Lite 500 requests per day; free-tier data is used to improve Google's products. Google has cut free quotas before.
- Local models through Ollama: free and private, but only usable on a developer machine with enough memory or a GPU, not on the free server.

## Decision

| Role | Provider and model | Why |
| --- | --- | --- |
| Chat answers | Mistral, free mode, a current small/medium model chosen by eval | highest free limits, EU hosting, training opt-out |
| Fallback when the primary fails or hits limits | Gemini Flash-Lite (3.5 or 3.1), free tier | different provider, 500 requests a day |
| LLM judge in evals | Gemini Flash-Lite | a different model family from the one answering, so the judge does not favour its own answers |
| Embeddings | `bge-m3` on Ollama on our own server | free, private, multilingual, runs on CPU |
| Unit and integration tests | fakes and WireMock | no real model calls in tests |

- Opt out of training in the Mistral Admin panel on day one.
- Spring AI starters: Mistral AI and Google GenAI (`spring-ai-starter-model-google-genai`), both only inside the `llm` module; the active model is a property, so switching is a config change plus an eval run.
- Rate limits are handled in `llm`: client-side limiter, retry with backoff on 429, then fallback; evals run one at a time.

## Alternatives considered

- Claude (paid API): best quality for the money spent, but not free; stays the first candidate once there is a budget.
- Gemini Flash as primary: 20 requests a day is too few even for development.
- Local chat model on the server: too slow on 2 Arm cores; possible later on a GPU machine.

## Consequences

- Good: zero cost; EU primary; fallback is real from day one (phase 5 needs it anyway); judge independent from the answering model.
- Bad / cost: free tiers can change or shrink without notice; both free tiers may train on data, which is acceptable only because the data is synthetic (ADR 0006); Croatian answer quality is unproven.
- Revisit when: phase 2 eval numbers are in (compare the candidates on the first 20 questions), a free tier changes, or real data is approved (then a paid tier without training, or a self-hosted model, is required).
