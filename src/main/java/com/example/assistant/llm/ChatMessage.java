package com.example.assistant.llm;

import java.util.Objects;

/** One message with its role. */
public record ChatMessage(Role role, String content) {

    public ChatMessage {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(content, "content");
    }
}
