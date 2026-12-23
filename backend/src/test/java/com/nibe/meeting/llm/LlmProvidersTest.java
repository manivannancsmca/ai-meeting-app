package com.nibe.meeting.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.google.genai.types.HttpOptions;
import com.nibe.meeting.llm.LlmProperties.Provider;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Checks what is really sent to the providers, using a small local server instead of them. */
class LlmProvidersTest {

    private static final String SCHEMA = "{\"type\":\"object\",\"properties\":{\"text\":{\"type\":\"string\"}},\"required\":[\"text\"]}";

    private HttpServer server;
    private String url;
    private volatile String path;
    private volatile JsonNode request;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
        url = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void ollama() {
        reply("""
                {"model":"m","created_at":"2026-12-22T10:00:00Z","message":{"role":"assistant","content":"{}"},
                 "done":true,"done_reason":"stop","prompt_eval_count":12,"eval_count":3}""");
        ChatResponse response = call(LlmConfig.ollama("local", settings(Provider.OLLAMA), url, Duration.ofSeconds(5)));
        assertThat(path).isEqualTo("/api/chat");
        assertThat(request.path("model").asString()).isEqualTo("m");
        assertThat(request.path("stream").asBoolean()).isFalse();
        assertThat(request.path("format").path("required").path(0).asString()).isEqualTo("text");
        assertThat(request.path("options").path("num_ctx").asInt()).isEqualTo(8192);
        assertThat(request.path("options").path("num_predict").asInt()).isEqualTo(1800);
        assertThat(request.path("messages").size()).isEqualTo(2);
        assertThat(response.getMetadata().getUsage().getPromptTokens()).isEqualTo(12);
        assertThat(response.getResult().getOutput().getText()).isEqualTo("{}");
    }

    @Test
    void gemini() {
        reply("""
                {"candidates":[{"content":{"role":"model","parts":[{"text":"{}"}]},"finishReason":"STOP"}],
                 "usageMetadata":{"promptTokenCount":12,"candidatesTokenCount":3,"totalTokenCount":15}}""");
        ChatResponse response = call(LlmConfig.gemini("gemini", settings(Provider.GEMINI),
                HttpOptions.builder().baseUrl(url).build(), "test-key"));
        assertThat(path).endsWith("/models/m:generateContent");
        JsonNode config = request.path("generationConfig");
        assertThat(config.path("responseMimeType").asString()).isEqualTo("application/json");
        assertThat(config.toString()).contains("\"text\"");
        assertThat(request.path("systemInstruction").toString()).contains("rules");
        assertThat(response.getMetadata().getUsage().getPromptTokens()).isEqualTo(12);
        assertThat(response.getResult().getOutput().getText()).isEqualTo("{}");
    }

    @Test
    void stoppedOllamaIsUnavailableButAMissingModelIsAFailure() {
        LlmModel model = LlmConfig.ollama("local", settings(Provider.OLLAMA), url, Duration.ofSeconds(5));
        var properties = new LlmProperties(Duration.ofSeconds(5), url, "bge-m3", 0, false, null, Map.of("local", model.settings()),
                Map.of(LlmTask.OVERVIEW, List.of("local")));
        var llm = new LlmOrchestrator(properties, new LlmModels(List.of(model)), mock(LlmUsageLog.class), mock(TokenBudget.class), new JsonMapper(),
                ObservationRegistry.NOOP, new SimpleMeterRegistry());

        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(404, 0);
            exchange.close();
        });
        assertThatThrownBy(() -> llm.ask(new LlmRequest(LlmTask.OVERVIEW, null, null, List.of(), "s", "u", SCHEMA), Object.class))
                .isInstanceOf(LlmFailedException.class).hasMessageContaining("Is it installed?");
        server.stop(0);
        assertThatThrownBy(() -> llm.ask(new LlmRequest(LlmTask.OVERVIEW, null, null, List.of(), "s", "u", SCHEMA), Object.class))
                .isInstanceOf(LlmUnavailableException.class);
    }

    private static ChatResponse call(LlmModel model) {
        return model.chat().call(new Prompt(List.of(new SystemMessage("rules"), new UserMessage("task")),
                model.options().create(SCHEMA, 0)));
    }

    private void reply(String json) {
        server.createContext("/", exchange -> {
            path = exchange.getRequestURI().getPath();
            request = new JsonMapper().readTree(exchange.getRequestBody().readAllBytes());
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    private static LlmProperties.Model settings(Provider provider) {
        return new LlmProperties.Model(provider, "m", 10, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
