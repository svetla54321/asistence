package com.example.assistant.llm;

import java.util.Arrays;
import java.util.Objects;

/** A vector. Copies the array on the way in and out; equality compares contents. */
public record Embedding(float[] vector) {

    public Embedding {
        Objects.requireNonNull(vector, "vector");
        vector = vector.clone();
    }

    @Override
    public float[] vector() {
        return vector.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Embedding that && Arrays.equals(vector, that.vector);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(vector);
    }

    /** Dimension only: embeddings can be partly inverted back to the text. */
    @Override
    public String toString() {
        return "Embedding[dimension=%d]".formatted(vector.length);
    }
}
