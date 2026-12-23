package com.nibe.meeting.llm;

import java.util.List;

/** Turns texts into vectors. Texts with a similar meaning get similar vectors, also across languages. */
public interface Embedder {

    /** Only vectors of the same model can be compared. */
    String model();

    /** @throws LlmUnavailableException when the model cannot be used at the moment. The message is safe to show. */
    List<float[]> embed(List<String> texts);
}
