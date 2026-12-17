package com.example.assistant.llm;

import java.util.List;
import java.util.Objects;

public record ChatRequest(List<ChatMessage> messages, PromptRef prompt) {

    public ChatRequest {
        Objects.requireNonNull(messages, "messages");
        Objects.requireNonNull(prompt, "prompt");
        messages = List.copyOf(messages); // rejects null elements with NullPointerException
        if (messages.isEmpty()) {
            throw new IllegalArgumentException("messages must not be empty");
        }
    }

    /** Counts and the prompt only: messages hold user questions and retrieved chunks. */
    @Override
    public String toString() {
        return "ChatRequest[messages=%d, prompt=%s v%d]".formatted(messages.size(), prompt.name(), prompt.version());
    }
}
