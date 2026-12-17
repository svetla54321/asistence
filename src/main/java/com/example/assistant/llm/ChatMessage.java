package com.example.assistant.llm;

import java.util.Objects;

public record ChatMessage(Role role, String content) {

    public ChatMessage {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(content, "content");
    }

    /** Leaves out the content, which can be user text. */
    @Override
    public String toString() {
        return "ChatMessage[role=%s, chars=%d]".formatted(role, content.length());
    }
}
