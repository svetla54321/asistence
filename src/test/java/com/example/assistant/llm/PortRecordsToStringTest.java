package com.example.assistant.llm;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The port records end up in logs and exception messages, so their toString must not carry user text. */
class PortRecordsToStringTest {

    private static final String SECRET = "salary of Ana Horvat";

    @Test
    void messageShowsRoleAndLengthButNotContent() {
        String text = new ChatMessage(Role.USER, SECRET).toString();

        assertThat(text).doesNotContain(SECRET).contains("USER").contains("chars=" + SECRET.length());
    }

    @Test
    void requestShowsCountAndPromptButNotMessages() {
        ChatRequest request = new ChatRequest(
                List.of(new ChatMessage(Role.SYSTEM, "rules"), new ChatMessage(Role.USER, SECRET)),
                new PromptRef("answer", 2));

        assertThat(request.toString())
                .doesNotContain(SECRET)
                .doesNotContain("rules")
                .contains("messages=2")
                .contains("answer v2");
    }

    @Test
    void resultAndEventsLeaveOutAnswerText() {
        ChatResult result =
                new ChatResult(SECRET, "fake-chat-v1", new TokenUsage(3, 4), FinishReason.STOP, Duration.ZERO);

        assertThat(result.toString()).doesNotContain(SECRET).contains("fake-chat-v1");
        assertThat(new ChatEvent.Completed(result).toString()).doesNotContain(SECRET);
        assertThat(new ChatEvent.Token(SECRET).toString()).doesNotContain(SECRET);
    }

    @Test
    void embeddingShowsDimensionOnly() {
        assertThat(new Embedding(new float[] {0.25f, 0.5f}).toString()).isEqualTo("Embedding[dimension=2]");
    }
}
