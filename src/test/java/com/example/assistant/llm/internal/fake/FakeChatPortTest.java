package com.example.assistant.llm.internal.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.assistant.llm.ChatEvent;
import com.example.assistant.llm.ChatMessage;
import com.example.assistant.llm.ChatRequest;
import com.example.assistant.llm.ChatResult;
import com.example.assistant.llm.PromptRef;
import com.example.assistant.llm.Role;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FakeChatPortTest {

    private final FakeChatPort port = new FakeChatPort(Clock.systemUTC(), Duration.ZERO);

    private static ChatRequest request(String userText) {
        return new ChatRequest(
                List.of(new ChatMessage(Role.SYSTEM, "be brief"), new ChatMessage(Role.USER, userText)),
                new PromptRef("answer", 2));
    }

    @Test
    void sameRequestGivesSameAnswer() {
        assertThat(port.call(request("pozdrav svijete")).text())
                .isEqualTo(port.call(request("pozdrav svijete")).text());
    }

    @Test
    void answerStartsWithFakeMarkerAndQuotesLastUserMessage() {
        ChatResult result = port.call(request("koliko je sati"));

        assertThat(result.text())
                .isEqualTo("[fake] koliko je sati (prompt answer v2, 2 messages)")
                .startsWith("[fake]");
        assertThat(result.modelId()).isEqualTo("fake-chat-v1");
    }

    @Test
    void tokensConcatenateToCompletedText() {
        List<ChatEvent> events = new ArrayList<>();
        port.stream(request("a b c"), events::add);

        String tokens = events.stream()
                .filter(ChatEvent.Token.class::isInstance)
                .map(e -> ((ChatEvent.Token) e).text())
                .reduce("", String::concat);
        ChatEvent.Completed completed = (ChatEvent.Completed) events.getLast();
        assertThat(tokens).isEqualTo(completed.result().text());
        assertThat(events.getFirst()).isInstanceOf(ChatEvent.Token.class);
    }

    @Test
    void completedIsLastAndOnlyOnce() {
        List<ChatEvent> events = new ArrayList<>();
        ChatResult returned = port.stream(request("x"), events::add);

        assertThat(events.stream().filter(ChatEvent.Completed.class::isInstance))
                .hasSize(1);
        assertThat(events.getLast()).isEqualTo(new ChatEvent.Completed(returned));
    }

    @Test
    void listenerExceptionStopsStreamAndPropagates() {
        List<ChatEvent> seen = new ArrayList<>();
        IllegalStateException boom = new IllegalStateException("cancel");

        assertThatThrownBy(() -> port.stream(request("a b c"), event -> {
                    seen.add(event);
                    throw boom;
                }))
                .isSameAs(boom);
        assertThat(seen).hasSize(1);
    }

    @Test
    void callAndStreamGiveSameText() {
        ChatRequest request = request("isti tekst");

        assertThat(port.call(request).text())
                .isEqualTo(port.stream(request, _ -> {}).text());
    }

    @Test
    void positiveDelayGivesSameEventsInOrder() {
        FakeChatPort delayed = new FakeChatPort(Clock.systemUTC(), Duration.ofMillis(1));
        List<ChatEvent> fast = new ArrayList<>();
        List<ChatEvent> slow = new ArrayList<>();
        port.stream(request("a b"), fast::add);
        delayed.stream(request("a b"), slow::add);

        assertThat(slow.stream().filter(ChatEvent.Token.class::isInstance).toList())
                .isEqualTo(
                        fast.stream().filter(ChatEvent.Token.class::isInstance).toList());
    }
}
