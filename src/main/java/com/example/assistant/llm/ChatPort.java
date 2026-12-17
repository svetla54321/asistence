package com.example.assistant.llm;

import java.util.function.Consumer;

/** Chat model port. Blocking; callers run on virtual threads. */
public interface ChatPort {

    /** Returns the full answer. */
    ChatResult call(ChatRequest request);

    /**
     * Emits {@link ChatEvent.Token} events in order, then one {@link ChatEvent.Completed}. The listener cancels the
     * stream by throwing; the exception propagates to the caller.
     */
    ChatResult stream(ChatRequest request, Consumer<ChatEvent> listener);
}
