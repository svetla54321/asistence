package com.example.assistant.llm.internal.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.example.assistant.llm.Embedding;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class FakeEmbeddingPortTest {

    private final FakeEmbeddingPort port = new FakeEmbeddingPort();

    @Test
    void sameTextGivesEqualVector() {
        assertThat(port.embed(List.of("tekst"))).isEqualTo(port.embed(List.of("tekst")));
    }

    @Test
    void differentTextsGiveDifferentVectors() {
        List<Embedding> result = port.embed(List.of("jedan", "dva"));

        assertThat(result.get(0)).isNotEqualTo(result.get(1));
    }

    @Test
    void vectorsHave1024DimensionsAndUnitNorm() {
        assertThat(port.dimension()).isEqualTo(1024);
        assertThat(port.modelId()).isEqualTo("fake-embedding-v1");
        for (Embedding e : port.embed(List.of("a", "bb", "čćžšđ"))) {
            float[] v = e.vector();
            double sum = 0;
            for (float f : v) {
                sum += (double) f * f;
            }
            assertThat(v).hasSize(1024);
            assertThat(Math.sqrt(sum)).isCloseTo(1.0, within(1e-6));
        }
    }

    @Test
    void diacriticsGiveStableVector() {
        float[] v = port.embed(List.of("čćžšđ")).getFirst().vector();

        assertThat(Arrays.copyOf(v, 3)).containsExactly(EXPECTED_PREFIX);
    }

    private static final float[] EXPECTED_PREFIX = {0.03774164f, -0.040868897f, -0.052009296f};

    @Test
    void emptyInputGivesEmptyList() {
        assertThat(port.embed(List.of())).isEmpty();
    }

    @Test
    void blankTextGivesValidVector() {
        Embedding first = port.embed(List.of("  ")).getFirst();

        assertThat(first.vector()).hasSize(1024);
        assertThat(first).isEqualTo(port.embed(List.of("  ")).getFirst());
    }
}
