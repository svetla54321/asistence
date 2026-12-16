package com.example.assistant.llm.internal;

import java.util.Map;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;

/** Shows the active LLM provider and model ids in {@code /actuator/info}. */
final class LlmInfoContributor implements InfoContributor {

    private final Map<String, String> details;

    LlmInfoContributor(String provider, String chatModelId, String embeddingModelId) {
        this.details = Map.of("provider", provider, "chatModel", chatModelId, "embeddingModel", embeddingModelId);
    }

    @Override
    public void contribute(Info.Builder builder) {
        builder.withDetail("llm", details);
    }
}
