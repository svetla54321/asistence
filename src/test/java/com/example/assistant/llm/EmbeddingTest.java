package com.example.assistant.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmbeddingTest {

    @Test
    void embeddingIsNotChangedByCallerArray() {
        float[] source = {1f, 2f};
        Embedding embedding = new Embedding(source);

        source[0] = 99f;
        embedding.vector()[1] = 99f;

        assertThat(embedding.vector()).containsExactly(1f, 2f);
    }

    @Test
    void embeddingsWithSameValuesAreEqual() {
        Embedding a = new Embedding(new float[] {1f, 2f});
        Embedding b = new Embedding(new float[] {1f, 2f});

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        assertThat(a).isNotEqualTo(new Embedding(new float[] {1f, 3f}));
    }
}
