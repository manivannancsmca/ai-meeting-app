package com.nibe.meeting.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.nibe.meeting.llm.LlmProperties.Provider;
import com.nibe.meeting.llm.LlmUsageLog.Outcome;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import tools.jackson.databind.json.JsonMapper;

class LlmOrchestratorTest {

    record Reply(String text) {
    }

    private static final UUID USER = UUID.randomUUID();

    private final LlmUsageLog usage = mock(LlmUsageLog.class);
    private final TokenBudget budget = mock(TokenBudget.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final List<String> calls = new ArrayList<>();

    @Test
    void usesOnlyTheFirstModelWhenItWorks() {
        var llm = orchestrator(p -> FakeLlm.answer("{\"text\":\"hi\"}"), p -> FakeLlm.answer("{\"text\":\"second\"}"));
        assertThat(ask(llm)).isEqualTo(new LlmAnswer<>(new Reply("hi"), "first-model"));
        assertThat(calls).containsExactly("first 0.0");
    }

    @Test
    void repeatsAnInvalidAnswerWithMoreVariationThenUsesTheNextModel() {
        var llm = orchestrator(p -> FakeLlm.answer("{\"text\":\"cut o"), p -> FakeLlm.answer("{\"text\":\"second\"}"));
        assertThat(ask(llm).model()).isEqualTo("second-model");
        assertThat(calls).containsExactly("first 0.0", "first 0.4", "second 0.0");
        verify(usage, times(2)).add(eq(USER), any(), any(), any(), eq(Outcome.INVALID_ANSWER), any(), any());
        verify(usage).add(eq(USER), any(), any(), any(), eq(Outcome.OK), any(), any());
        assertThat(meters.counter("llm.retries", "model", "first-model").count()).isEqualTo(1);
        assertThat(meters.counter("llm.fallbacks", "model", "second-model").count()).isEqualTo(1);
    }

    @Test
    void unreachableIsDifferentFromFailed() {
        ChatModel unreachable = p -> {
            throw new IllegalStateException(new ConnectException());
        };
        ChatModel broken = p -> {
            throw new IllegalStateException("500");
        };
        assertThatThrownBy(() -> ask(orchestrator(unreachable, unreachable))).isInstanceOf(LlmUnavailableException.class);
        assertThat(calls).containsExactly("first 0.0", "second 0.0");
        assertThatThrownBy(() -> ask(orchestrator(broken, unreachable))).isInstanceOf(LlmFailedException.class);
    }

    @Test
    void leavesABrokenModelAloneForAWhile() {
        var llm = orchestrator(p -> {
            throw new IllegalStateException("500");
        }, p -> FakeLlm.answer("{\"text\":\"second\"}"));
        for (int i = 0; i < 5; i++) {
            assertThat(ask(llm).model()).isEqualTo("second-model");
        }
        assertThat(calls.stream().filter(c -> c.startsWith("first"))).hasSize(4);
        assertThat(meters.get("llm.circuit.open").tag("model", "first-model").gauge().value()).isEqualTo(1);
    }

    @Test
    void onlyModelsOnThisComputerSeePersonalData() {
        List<String> seen = new ArrayList<>();
        ChatModel local = p -> {
            seen.add(p.getUserMessage().getText());
            throw new IllegalStateException(new ConnectException());
        };
        ChatModel outside = p -> {
            seen.add(p.getUserMessage().getText());
            assertThat(p.getSystemMessage().getText()).startsWith("system").contains("Copy them exactly");
            return FakeLlm.answer("{\"text\":\"PERSON_1 has NUMBER_1\"}");
        };
        var gemini = new LlmProperties.Model(Provider.GEMINI, "gemini", 1000, BigDecimal.ONE, BigDecimal.TWO);
        var llm = orchestrator(new LlmModel("first", settings("first-model"), local, (schema, temperature) -> ChatOptions.builder().build()),
                new LlmModel("second", gemini, outside, (schema, temperature) -> ChatOptions.builder().build()));
        assertThat(ask(llm).value()).isEqualTo(new Reply("Ana has +968 9123 4567"));
        assertThat(seen).containsExactly("Call Ana at +968 9123 4567", "Call PERSON_1 at NUMBER_1");
    }

    @Test
    void asksNoModelWithoutBudget() {
        doThrow(new LlmBudgetException("used up")).when(budget).check(USER);
        var llm = orchestrator(p -> FakeLlm.answer("{}"), p -> FakeLlm.answer("{}"));
        assertThatThrownBy(() -> ask(llm)).isInstanceOf(LlmBudgetException.class);
        assertThat(calls).isEmpty();
    }

    @Test
    void saysWhenTheBudgetStartsAgain() {
        assertThat(TokenBudget.untilTomorrow(Instant.parse("2026-12-23T19:10:00Z"))).isEqualTo("about 5 hours");
        assertThat(TokenBudget.untilTomorrow(Instant.parse("2026-12-23T22:50:00Z"))).isEqualTo("about 1 hour");
        assertThat(TokenBudget.untilTomorrow(Instant.parse("2026-12-23T23:30:00Z"))).isEqualTo("less than an hour");
    }

    @Test
    void slowAnswersAreNoReasonToLeaveAModelAlone() {
        var breaker = CircuitBreaker.of("m", LlmOrchestrator.breakerRules(Duration.ofMinutes(15)));
        for (int i = 0; i < 10; i++) {
            breaker.onSuccess(5, TimeUnit.MINUTES);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        for (int i = 0; i < 4; i++) {
            breaker.onError(1, TimeUnit.SECONDS, new IllegalStateException());
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
    }

    @Test
    void estimatesCost() {
        assertThat(LlmUsageLog.cost(settings("m"), 1_000_000, 500_000)).isEqualByComparingTo("2");
    }

    private static LlmAnswer<Reply> ask(LlmOrchestrator llm) {
        return llm.ask(new LlmRequest(LlmTask.OVERVIEW, USER, null, List.of("Ana Silva"), "system", "Call Ana at +968 9123 4567", "{}"), Reply.class);
    }

    private LlmOrchestrator orchestrator(ChatModel first, ChatModel second) {
        return orchestrator(model("first", first), model("second", second));
    }

    private LlmOrchestrator orchestrator(LlmModel first, LlmModel second) {
        var properties = new LlmProperties(Duration.ofSeconds(1), "", "bge-m3", 0, false, null,
                Map.of("first", settings("first-model"), "second", settings("second-model")),
                Map.of(LlmTask.OVERVIEW, List.of("first", "switched-off", "second")));
        return new LlmOrchestrator(properties, new LlmModels(List.of(first, second)),
                usage, budget, new JsonMapper(), ObservationRegistry.NOOP, meters);
    }

    private LlmModel model(String id, ChatModel chat) {
        return new LlmModel(id, settings(id + "-model"), prompt -> {
            calls.add(id + " " + prompt.getOptions().getTemperature());
            return chat.call(prompt);
        }, (schema, temperature) -> ChatOptions.builder().temperature(temperature).build());
    }

    private static LlmProperties.Model settings(String name) {
        return new LlmProperties.Model(Provider.OLLAMA, name, 1000, BigDecimal.ONE, BigDecimal.TWO);
    }
}
