package com.example.assistant.llm;

import java.util.List;

/** Embedding model port. The model and dimension are fixed per index. */
public interface EmbeddingPort {

    /** One embedding per input text, in order; an empty input gives an empty list. */
    List<Embedding> embed(List<String> texts);

    String modelId();

    int dimension();
}
