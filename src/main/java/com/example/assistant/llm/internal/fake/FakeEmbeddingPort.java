package com.example.assistant.llm.internal.fake;

import com.example.assistant.llm.Embedding;
import com.example.assistant.llm.EmbeddingPort;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.SplittableRandom;

/** Deterministic embeddings from a hash of the text. Not a real model; for tests and local runs only. */
public final class FakeEmbeddingPort implements EmbeddingPort {

    public static final String MODEL_ID = "fake-embedding-v1";
    public static final int DIMENSION = 1024;

    @Override
    public List<Embedding> embed(List<String> texts) {
        return texts.stream().map(FakeEmbeddingPort::embedOne).toList();
    }

    @Override
    public String modelId() {
        return MODEL_ID;
    }

    @Override
    public int dimension() {
        return DIMENSION;
    }

    private static Embedding embedOne(String text) {
        SplittableRandom random = new SplittableRandom(seed(text));
        double[] values = new double[DIMENSION];
        double sumOfSquares = 0;
        for (int i = 0; i < DIMENSION; i++) {
            values[i] = random.nextDouble() * 2 - 1;
            sumOfSquares += values[i] * values[i];
        }
        double norm = Math.sqrt(sumOfSquares);
        float[] vector = new float[DIMENSION];
        for (int i = 0; i < DIMENSION; i++) {
            vector[i] = (float) (values[i] / norm);
        }
        return new Embedding(vector);
    }

    private static long seed(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(hash, 0, Long.BYTES).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", e);
        }
    }
}
