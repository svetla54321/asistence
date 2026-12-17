package com.example.assistant.llm;

import java.util.Objects;

/** One message with its role. {@link #toString()} leaves out the content, which can be user text. */
public record ChatMessage(Role role, String content) {

    public ChatMessage {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(content, "content");
    }

    @Override
    public String toString() {
        return "ChatMessage[role=%s, chars=%d]".formatted(role, content.length());
    }
}
