package com.example.assistant.llm.internal;

import com.example.assistant.llm.ChatPort;
import com.example.assistant.llm.EmbeddingPort;
import com.example.assistant.llm.internal.fake.FakeChatPort;
import com.example.assistant.llm.internal.fake.FakeEmbeddingPort;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Wires the LLM ports for the configured provider and refuses fakes under profile {@code prod}. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LlmProperties.class)
class LlmConfiguration {

    LlmConfiguration(LlmProperties properties, Environment environment) {
        if (properties.provider() == LlmProperties.Provider.FAKE && environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException(
                    "assistant.llm.provider=fake is not allowed in prod; configure a real provider");
        }
    }

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ChatPort chatPort(LlmProperties properties, Clock clock) {
        return switch (properties.provider()) {
            case FAKE -> new FakeChatPort(clock, properties.fake().tokenDelay());
        };
    }

    @Bean
    EmbeddingPort embeddingPort(LlmProperties properties) {
        return switch (properties.provider()) {
            case FAKE -> new FakeEmbeddingPort();
        };
    }

    @Bean
    LlmInfoContributor llmInfoContributor(LlmProperties properties, EmbeddingPort embedding) {
        // ChatPort has no modelId(), so the chat model id comes from the same per-provider switch as the bean
        String chatModelId = switch (properties.provider()) {
            case FAKE -> FakeChatPort.MODEL_ID;
        };
        return new LlmInfoContributor(properties.provider().id(), chatModelId, embedding.modelId());
    }
}
