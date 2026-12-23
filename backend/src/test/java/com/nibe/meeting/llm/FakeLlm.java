package com.nibe.meeting.llm;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/** Replaces the language models in integration tests. Tests set the answers; without one, nothing is found. */
@Configuration
public class FakeLlm {

    public static final Map<LlmTask, String> ANSWERS = new ConcurrentHashMap<>();
    public static volatile boolean offline;
    /** The last request of each task. */
    public static final Map<LlmTask, String> REQUESTS = new ConcurrentHashMap<>();

    private static final List<String> EMBEDDED = new CopyOnWriteArrayList<>();

    /** How many texts with this content were turned into vectors. */
    public static long embedded(String content) {
        return EMBEDDED.stream().filter(text -> text.contains(content)).count();
    }

    public static void reset() {
        offline = false;
        ANSWERS.putAll(Map.of(
                LlmTask.MEETING_NOTES, "{\"topics\":[],\"points\":[],\"questions\":[],\"risks\":[],\"nextSteps\":[]}",
                LlmTask.ACTION_ITEMS, "{\"actionItems\":[]}",
                LlmTask.DECISIONS, "{\"decisions\":[]}",
                LlmTask.OVERVIEW, "{\"objective\":\"\",\"overview\":\"A short meeting.\"}",
                LlmTask.ANSWER, "{\"found\":false,\"statements\":[]}"));
        REQUESTS.clear();
    }

    @Bean
    @Primary
    LlmModels fakeModels() {
        reset();
        var settings = new LlmProperties.Model(LlmProperties.Provider.OLLAMA, "fake-llm", 100_000, BigDecimal.ONE, BigDecimal.TWO);
        return new LlmModels(List.of(new LlmModel("local", settings, prompt -> {
            if (offline) {
                throw new IllegalStateException(new ConnectException());
            }
            String user = prompt.getUserMessage().getText();
            LlmTask task = user.contains("answer the question") ? LlmTask.ANSWER
                    : user.contains("list the action items") ? LlmTask.ACTION_ITEMS
                    : user.contains("list proposals and decisions") ? LlmTask.DECISIONS
                    : user.contains("Write a summary") ? LlmTask.OVERVIEW : LlmTask.MEETING_NOTES;
            REQUESTS.put(task, user);
            return answer(ANSWERS.get(task));
        }, (schema, temperature) -> ChatOptions.builder().temperature(temperature).build())));
    }

    /** Texts are similar when they share words. That is enough to test everything around the real model. */
    @Bean
    @Primary
    Embedder fakeEmbedder() {
        return new Embedder() {
            @Override
            public String model() {
                return "fake-embedder";
            }

            @Override
            public List<float[]> embed(List<String> texts) {
                if (offline) {
                    throw new LlmUnavailableException("Waiting for the search model");
                }
                EMBEDDED.addAll(texts);
                return texts.stream().map(FakeLlm::vector).toList();
            }
        };
    }

    private static float[] vector(String text) {
        float[] vector = new float[1024];
        vector[0] = 0.01f; // a vector of zeros has no direction
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (word.length() > 3) {
                vector[1 + Math.floorMod(word.hashCode(), 1023)] = 1;
            }
        }
        return vector;
    }

    static ChatResponse answer(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(1000, 100)).build());
    }
}
