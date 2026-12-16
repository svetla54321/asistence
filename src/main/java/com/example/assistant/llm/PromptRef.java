package com.example.assistant.llm;

import java.util.Objects;

/** Reference to a versioned prompt (`prompts/<name>/v<version>.st`). */
public record PromptRef(String name, int version) {

    public PromptRef {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("prompt name must not be blank");
        }
        if (version < 1) {
            throw new IllegalArgumentException("prompt version must be at least 1: " + version);
        }
    }
}
