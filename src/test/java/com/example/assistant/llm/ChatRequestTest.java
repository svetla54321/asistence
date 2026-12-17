package com.example.assistant.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChatRequestTest {

    private static final PromptRef PROMPT = new PromptRef("answer", 1);

    @Test
    void rejectsEmptyMessageList() {
        assertThatThrownBy(() -> new ChatRequest(List.of(), PROMPT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNullMessageInList() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(null);
        assertThatThrownBy(() -> new ChatRequest(messages, PROMPT)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void rejectsNullPrompt() {
        assertThatThrownBy(() -> new ChatRequest(List.of(new ChatMessage(Role.USER, "hi")), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void rejectsPromptVersionBelowOne() {
        assertThatThrownBy(() -> new PromptRef("answer", 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsBlankPromptName() {
        assertThatThrownBy(() -> new PromptRef("  ", 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void copiesMessagesDefensively() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(new ChatMessage(Role.USER, "first"));
        ChatRequest request = new ChatRequest(messages, PROMPT);

        messages.add(new ChatMessage(Role.USER, "second"));

        assertThat(request.messages()).hasSize(1);
    }
}
