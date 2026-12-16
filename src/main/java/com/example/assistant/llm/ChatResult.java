package com.example.assistant.llm;

import java.time.Duration;
import java.util.Objects;

/** Result of a chat call. */
public record ChatResult(String text, String modelId, TokenUsage usage, FinishReason finishReason, Duration latency) {

    public ChatResult {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(modelId, "modelId");
        Objects.requireNonNull(usage, "usage");
        Objects.requireNonNull(finishReason, "finishReason");
        Objects.requireNonNull(latency, "latency");
    }
}
