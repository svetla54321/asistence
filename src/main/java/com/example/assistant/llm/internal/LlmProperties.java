package com.example.assistant.llm.internal;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Settings under {@code assistant.llm}. There is no default provider on purpose. */
@ConfigurationProperties("assistant.llm")
public record LlmProperties(Provider provider, @DefaultValue Fake fake) {

    public LlmProperties {
        if (provider == null) {
            throw new IllegalArgumentException(
                    "assistant.llm.provider is not set; set it (for example 'fake' with profile local)");
        }
        Objects.requireNonNull(fake, "fake");
    }

    /** Available providers; phase 1 has only the fake. */
    public enum Provider {
        FAKE;

        String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Settings of the fake provider. */
    public record Fake(Duration tokenDelay) {

        public Fake {
            tokenDelay = tokenDelay == null ? Duration.ZERO : tokenDelay;
        }
    }
}
