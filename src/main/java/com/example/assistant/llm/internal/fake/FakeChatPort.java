package com.example.assistant.llm.internal.fake;

import com.example.assistant.llm.ChatEvent;
import com.example.assistant.llm.ChatMessage;
import com.example.assistant.llm.ChatPort;
import com.example.assistant.llm.ChatRequest;
import com.example.assistant.llm.ChatResult;
import com.example.assistant.llm.FinishReason;
import com.example.assistant.llm.Role;
import com.example.assistant.llm.TokenUsage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.function.Consumer;

/** Deterministic chat answers that start with {@code [fake]}. Not a real model; for tests and local runs only. */
public final class FakeChatPort implements ChatPort {

    public static final String MODEL_ID = "fake-chat-v1";

    private final Clock clock;
    private final Duration tokenDelay;

    public FakeChatPort(Clock clock, Duration tokenDelay) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.tokenDelay = Objects.requireNonNull(tokenDelay, "tokenDelay");
        if (tokenDelay.isNegative()) {
            throw new IllegalArgumentException("tokenDelay must not be negative");
        }
    }

    @Override
    public ChatResult call(ChatRequest request) {
        Instant start = clock.instant();
        return result(request, answer(request), start);
    }

    @Override
    public ChatResult stream(ChatRequest request, Consumer<ChatEvent> listener) {
        Instant start = clock.instant();
        String text = answer(request);
        String[] words = text.split(" ", -1);
        for (int i = 0; i < words.length; i++) {
            pause();
            listener.accept(new ChatEvent.Token(i < words.length - 1 ? words[i] + " " : words[i]));
        }
        ChatResult result = result(request, text, start);
        listener.accept(new ChatEvent.Completed(result));
        return result;
    }

    private ChatResult result(ChatRequest request, String text, Instant start) {
        int input = request.messages().stream()
                .mapToInt(message -> wordCount(message.content()))
                .sum();
        return new ChatResult(
                text,
                MODEL_ID,
                new TokenUsage(input, wordCount(text)),
                FinishReason.STOP,
                Duration.between(start, clock.instant()));
    }

    private static String answer(ChatRequest request) {
        String lastUser = request.messages().reversed().stream()
                .filter(message -> message.role() == Role.USER)
                .map(ChatMessage::content)
                .findFirst()
                .orElse("");
        return "[fake] %s (prompt %s v%d, %d messages)"
                .formatted(
                        lastUser,
                        request.prompt().name(),
                        request.prompt().version(),
                        request.messages().size());
    }

    private static int wordCount(String text) {
        String trimmed = text.strip();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }

    private void pause() {
        if (tokenDelay.isZero()) {
            return;
        }
        try {
            Thread.sleep(tokenDelay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Fake stream interrupted", e);
        }
    }
}
