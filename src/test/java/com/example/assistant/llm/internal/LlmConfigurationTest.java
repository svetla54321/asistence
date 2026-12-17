package com.example.assistant.llm.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.assistant.llm.ChatPort;
import com.example.assistant.llm.EmbeddingPort;
import com.example.assistant.llm.internal.fake.FakeChatPort;
import com.example.assistant.llm.internal.fake.FakeEmbeddingPort;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class LlmConfigurationTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(LlmConfiguration.class);

    @Test
    void failsWithoutProvider() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(rootMessages(context.getStartupFailure())).contains("assistant.llm.provider");
        });
    }

    @Test
    void failsWithFakeProviderUnderProdProfile() {
        runner.withPropertyValues("assistant.llm.provider=fake", "spring.profiles.active=prod")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(rootMessages(context.getStartupFailure())).contains("not allowed in prod");
                });
    }

    @Test
    void wiresFakesWhenProviderIsFake() {
        runner.withPropertyValues("assistant.llm.provider=fake").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ChatPort.class)).isInstanceOf(FakeChatPort.class);
            assertThat(context.getBean(EmbeddingPort.class)).isInstanceOf(FakeEmbeddingPort.class);
            assertThat(context).doesNotHaveBean(Clock.class);
        });
    }

    /**
     * AC19. The file's {@code 0ms} equals the record default, so the bound value alone proves nothing: the proof is
     * that the property exists only when config data (application.yml and its imports) is loaded.
     */
    @Test
    void importsTokenDelayFromConfigLlmYml() {
        runner.withPropertyValues("assistant.llm.provider=fake")
                .run(context -> assertThat(context.getEnvironment().getProperty("assistant.llm.fake.token-delay"))
                        .isNull());

        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("assistant.llm.provider=fake")
                .run(context -> {
                    assertThat(context.getEnvironment().getProperty("assistant.llm.fake.token-delay"))
                            .isEqualTo("0ms");
                    assertThat(context.getEnvironment().getPropertySources().stream()
                                    .filter(source -> source.getName().contains("config/llm.yml")))
                            .singleElement()
                            .satisfies(source -> assertThat(source.getProperty("assistant.llm.fake.token-delay"))
                                    .hasToString("0ms"));
                    assertThat(context.getBean(LlmProperties.class).fake().tokenDelay())
                            .isEqualTo(Duration.ZERO);
                });
    }

    @Test
    void bindsPositiveTokenDelayFromProperty() {
        runner.withPropertyValues("assistant.llm.provider=fake", "assistant.llm.fake.token-delay=5ms")
                .run(context -> assertThat(
                                context.getBean(LlmProperties.class).fake().tokenDelay())
                        .isEqualTo(Duration.ofMillis(5)));
    }

    private static String rootMessages(Throwable failure) {
        StringBuilder all = new StringBuilder();
        for (Throwable t = failure; t != null; t = t.getCause()) {
            all.append(t.getMessage()).append('\n');
        }
        return all.toString();
    }
}
