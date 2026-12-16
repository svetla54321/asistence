package com.example.assistant.retrieval;

import com.example.assistant.llm.internal.fake.FakeEmbeddingPort;

/** Planted boundary violation for the T7 red run; reverted in the next commit. */
final class PlantedViolation {

    private PlantedViolation() {}

    static String modelId() {
        return new FakeEmbeddingPort().modelId();
    }
}
