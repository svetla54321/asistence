---
paths:
  - "src/main/java/**/llm/**"
---
- Every call records model id, prompt version, input/output tokens, cost (EUR) and latency on the current span.
- Retry only on 429, 5xx and timeouts, with backoff and jitter; never retry on 4xx validation errors.
- On primary model failure, fall back to the model in `assistant.llm.fallback-model`; log the switch.
- Structured output is parsed into records and validated; on invalid JSON, retry once with the parse error in the prompt.
- Price tables live in `application.yml` (`assistant.llm.pricing`), not in code.
