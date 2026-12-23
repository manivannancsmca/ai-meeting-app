package com.nibe.meeting.llm;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.nibe.meeting.monitoring.StartAtZero;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/** Connects the configured models. This is the only class that knows the providers. */
@Configuration
public class LlmConfig {

    /** Ollama silently cuts off longer input, so callers must stay below it. See TranscriptPart. */
    private static final int OLLAMA_CONTEXT_TOKENS = 8192;
    private static final int OLLAMA_MAX_ANSWER_TOKENS = 1800;
    private static final int GEMINI_MAX_ANSWER_TOKENS = 8192;

    private static final Duration EMBEDDING_TIMEOUT = Duration.ofMinutes(5);

    /** Repeating is the job of LlmOrchestrator, which can also switch to another model. */
    private static final RetryTemplate NO_RETRY = new RetryTemplate(RetryPolicy.withMaxRetries(0));

    @Bean
    LlmModels llmModels(LlmProperties properties) {
        List<LlmModel> models = properties.models().entrySet().stream()
                .filter(entry -> isEnabled(entry.getValue(), properties))
                .map(entry -> create(entry.getKey(), entry.getValue(), properties))
                .toList();
        return new LlmModels(models);
    }

    /** Always local: there is no second choice, because vectors of different models cannot be compared. */
    @Bean
    Embedder embedder(LlmProperties properties, ObservationRegistry observations, MeterRegistry meters) {
        StartAtZero.observation(meters, "llm.embedding", "model", properties.embeddingModel());
        return new OllamaEmbedder(ollamaApi(properties.ollamaUrl(), EMBEDDING_TIMEOUT), properties.embeddingModel(), observations);
    }

    private static boolean isEnabled(LlmProperties.Model model, LlmProperties properties) {
        return switch (model.provider()) {
            case OLLAMA -> true;
            case GEMINI -> {
                if (properties.geminiEnabled()
                        && !(StringUtils.hasText(properties.geminiApiKey()) && StringUtils.hasText(model.name()))) {
                    throw new IllegalStateException("GEMINI_ENABLED needs GEMINI_API_KEY and GEMINI_MODEL");
                }
                yield properties.geminiEnabled();
            }
        };
    }

    private static LlmModel create(String id, LlmProperties.Model model, LlmProperties properties) {
        return switch (model.provider()) {
            case OLLAMA -> ollama(id, model, properties.ollamaUrl(), properties.timeout());
            case GEMINI -> gemini(id, model, HttpOptions.builder()
                    .timeout((int) properties.timeout().toMillis()).build(), properties.geminiApiKey());
        };
    }

    static LlmModel ollama(String id, LlmProperties.Model model, String url, Duration timeout) {
        OllamaApi api = ollamaApi(url, timeout);
        return new LlmModel(id, model,
                OllamaChatModel.builder().ollamaApi(api).retryTemplate(NO_RETRY).build(),
                (schema, temperature) -> OllamaChatOptions.builder().model(model.name()).temperature(temperature)
                        .numCtx(OLLAMA_CONTEXT_TOKENS).numPredict(OLLAMA_MAX_ANSWER_TOKENS).outputSchema(schema).build());
    }

    static OllamaApi ollamaApi(String url, Duration timeout) {
        var http = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        http.setReadTimeout(timeout);
        return OllamaApi.builder().baseUrl(url).restClientBuilder(RestClient.builder().requestFactory(http)).build();
    }

    static LlmModel gemini(String id, LlmProperties.Model model, HttpOptions http, String apiKey) {
        Client client = Client.builder().apiKey(apiKey).httpOptions(http).build();
        return new LlmModel(id, model,
                GoogleGenAiChatModel.builder().genAiClient(client).retryTemplate(NO_RETRY)
                        .options(GoogleGenAiChatOptions.builder().model(model.name()).build()).build(),
                (schema, temperature) -> GoogleGenAiChatOptions.builder().model(model.name()).temperature(temperature)
                        .maxOutputTokens(GEMINI_MAX_ANSWER_TOKENS).outputSchema(schema).build());
    }
}
