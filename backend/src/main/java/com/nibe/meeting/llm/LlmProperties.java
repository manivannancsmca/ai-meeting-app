package com.nibe.meeting.llm;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param timeout       longest time for one answer
 * @param embeddingModel Ollama model for the search; must give vectors with 1024 numbers
 * @param dailyTokensPerUser tokens that one user can use in a day, input and output together. 0: no limit
 * @param geminiEnabled false by default, because Gemini receives meeting content outside this computer
 * @param models        available models by a name of our choice
 * @param routes        for each task the model names to try, best first
 */
@Validated
@ConfigurationProperties("app.llm")
public record LlmProperties(
        @NotNull Duration timeout,
        @NotNull String ollamaUrl,
        @NotNull String embeddingModel,
        @PositiveOrZero long dailyTokensPerUser,
        boolean geminiEnabled,
        String geminiApiKey,
        @NotEmpty Map<String, @Valid Model> models,
        @NotEmpty Map<LlmTask, @NotEmpty List<String>> routes) {

    public enum Provider {
        OLLAMA,
        GEMINI;

        /** Texts for a model that is not local leave this computer. */
        boolean isLocal() {
            return this == OLLAMA;
        }
    }

    /**
     * @param name        name of the model at its provider
     * @param inputPrice  US dollars for one million input tokens
     * @param outputPrice US dollars for one million output tokens
     */
    public record Model(
            @NotNull Provider provider,
            String name,
            @Min(1) int requestsPerMinute,
            @NotNull @PositiveOrZero BigDecimal inputPrice,
            @NotNull @PositiveOrZero BigDecimal outputPrice) {
    }
}
