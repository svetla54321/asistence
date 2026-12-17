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

    /** Leaves out the answer text, which can quote restricted documents. */
    @Override
    public String toString() {
        return "ChatResult[chars=%d, modelId=%s, usage=%s, finishReason=%s, latency=%s]"
                .formatted(text.length(), modelId, usage, finishReason, latency);
    }
}
