package com.example.assistant.llm;

import java.util.Objects;

/** Event emitted while streaming an answer. */
public sealed interface ChatEvent {

    /** A piece of answer text. */
    record Token(String text) implements ChatEvent {
        public Token {
            Objects.requireNonNull(text, "text");
        }

        @Override
        public String toString() {
            return "Token[chars=%d]".formatted(text.length());
        }
    }

    /** Final event, emitted exactly once. */
    record Completed(ChatResult result) implements ChatEvent {
        public Completed {
            Objects.requireNonNull(result, "result");
        }
    }
}
