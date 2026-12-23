package com.nibe.meeting.llm;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaApi.EmbeddingsRequest;

class OllamaEmbedder implements Embedder {

    private static final Logger log = LoggerFactory.getLogger(OllamaEmbedder.class);

    private final OllamaApi api;
    private final String model;
    private final ObservationRegistry observations;

    OllamaEmbedder(OllamaApi api, String model, ObservationRegistry observations) {
        this.api = api;
        this.model = model;
        this.observations = observations;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        List<float[]> vectors;
        try {
            vectors = Observation.createNotStarted("llm.embedding", observations)
                    .contextualName("embed").lowCardinalityKeyValue("model", model)
                    .highCardinalityKeyValue("texts", String.valueOf(texts.size()))
                    .observe(() -> api.embed(new EmbeddingsRequest(model, texts, null, null, true, null)).embeddings());
        } catch (RuntimeException e) {
            log.warn("Embedding model {} failed: {}", model, e.getClass().getName());
            throw new LlmUnavailableException(
                    "Waiting for the search model \"" + model + "\". Please check that Ollama is running and has this model.");
        }
        if (vectors == null || vectors.size() != texts.size()) {
            throw new IllegalStateException("Unexpected number of vectors");
        }
        return vectors;
    }
}
