package com.nibe.meeting.llm;

import com.nibe.meeting.llm.LlmUsageLog.Outcome;
import com.nibe.meeting.monitoring.StartAtZero;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The only way to talk to a language model. For each task it tries the configured models in order and adds
 * a second attempt, a circuit breaker, a rate limit, the token budget of the user, usage logging and measurements.
 * Models outside of this computer never see known personal data, see {@link PersonalData}.
 */
@Service
public class LlmOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(LlmOrchestrator.class);
    private static final int ATTEMPTS = 2;

    /** Always the same first answer. The second attempt needs some variation, or it would repeat the mistake. */
    private static final double[] TEMPERATURES = {0.0, 0.4};

    private final LlmProperties properties;
    private final LlmModels models;
    private final LlmUsageLog usageLog;
    private final TokenBudget budget;
    private final JsonMapper json;
    private final Map<String, CircuitBreaker> breakers;
    private final Map<String, RateLimiter> limiters;
    private final ObservationRegistry observations;
    private final Map<String, Counter> retries;
    private final Map<String, Counter> fallbacks;

    public LlmOrchestrator(LlmProperties properties, LlmModels models, LlmUsageLog usageLog, TokenBudget budget, JsonMapper json,
            ObservationRegistry observations, MeterRegistry meters) {
        this.properties = properties;
        this.models = models;
        this.usageLog = usageLog;
        this.budget = budget;
        this.json = json;
        this.breakers = models.all().stream().collect(Collectors.toMap(LlmModel::id, m -> CircuitBreaker.of(m.id(),
                breakerRules(properties.timeout()))));
        this.limiters = models.all().stream().collect(Collectors.toMap(LlmModel::id, m -> RateLimiter.of(m.id(),
                RateLimiterConfig.custom().limitForPeriod(m.settings().requestsPerMinute())
                        .limitRefreshPeriod(Duration.ofMinutes(1)).timeoutDuration(Duration.ofMinutes(1)).build())));
        this.observations = observations;
        this.retries = models.all().stream().collect(Collectors.toMap(LlmModel::id, m -> Counter.builder("llm.retries")
                .description("Second attempts").tag("model", m.settings().name()).register(meters)));
        this.fallbacks = models.all().stream().collect(Collectors.toMap(LlmModel::id, m -> Counter.builder("llm.fallbacks")
                .description("Requests that reached this model because an earlier one failed").tag("model", m.settings().name()).register(meters)));
        models.all().forEach(m -> Gauge.builder("llm.circuit.open", breakers.get(m.id()),
                breaker -> breaker.getState() == CircuitBreaker.State.OPEN ? 1 : 0)
                .description("1 while a model is left alone after repeated errors").tag("model", m.settings().name()).register(meters));
        properties.routes().forEach((task, route) -> route.stream().flatMap(id -> models.find(id).stream()).forEach(model -> {
            for (Outcome outcome : Outcome.values()) {
                StartAtZero.observation(meters, "llm.call", "provider", name(model.settings().provider()),
                        "model", model.settings().name(), "task", name(task), "outcome", name(outcome));
            }
        }));
    }

    /**
     * Asks for an answer in a fixed JSON form.
     *
     * @throws LlmBudgetException      when the user has no tokens left for today
     * @throws LlmUnavailableException when no model can be reached
     * @throws LlmFailedException      when no model gives a usable answer
     */
    public <T> LlmAnswer<T> ask(LlmRequest request, Class<T> type) {
        LlmTask task = request.task();
        budget.check(request.userId());
        String failure = null;
        List<LlmModel> route = route(task);
        for (LlmModel model : route) {
            if (model != route.getFirst()) {
                fallbacks.get(model.id()).increment();
            }
            try {
                return askModel(model, request, type);
            } catch (LlmUnavailableException e) {
                log.warn("Model {} is not available for {}", model.id(), task);
            } catch (LlmFailedException e) {
                log.warn("Model {} failed for {}", model.id(), task);
                failure = e.getMessage();
            }
        }
        if (failure == null) {
            throw new LlmUnavailableException("Waiting for the AI model service. Please check that Ollama is running.");
        }
        throw new LlmFailedException(failure);
    }

    /**
     * After repeated errors a model is left alone for a minute. A slow answer is not an error: without a graphics card,
     * minutes are normal, but the library would count everything above 60 seconds as a problem.
     */
    static CircuitBreakerConfig breakerRules(Duration timeout) {
        return CircuitBreakerConfig.custom().slidingWindowSize(6).minimumNumberOfCalls(4)
                .waitDurationInOpenState(Duration.ofMinutes(1)).slowCallDurationThreshold(timeout).build();
    }

    /** The names of the models that would be asked, in this order. */
    public List<String> modelsFor(LlmTask task) {
        return route(task).stream().map(model -> model.settings().name()).toList();
    }

    private List<LlmModel> route(LlmTask task) {
        return properties.routes().getOrDefault(task, List.of()).stream().flatMap(id -> models.find(id).stream()).toList();
    }

    private <T> LlmAnswer<T> askModel(LlmModel model, LlmRequest request, Class<T> type) {
        LlmTask task = request.task();
        // Personal data must not leave this computer. The answer gets the real values back before anything is checked.
        PersonalData personal = model.settings().provider().isLocal() ? null : new PersonalData(request.user(), request.names());
        String system = personal == null ? request.system() : request.system() + "\n" + PersonalData.EXPLANATION;
        String user = personal == null ? request.user() : personal.text();
        CircuitBreaker breaker = breakers.get(model.id());
        String failure = null;
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            if (!limiters.get(model.id()).acquirePermission() || !breaker.tryAcquirePermission()) {
                throw new LlmUnavailableException(model.id());
            }
            if (attempt > 0) {
                retries.get(model.id()).increment();
            }
            Prompt prompt = new Prompt(List.of(new SystemMessage(system), new UserMessage(user)),
                    model.options().create(request.jsonSchema(), TEMPERATURES[attempt]));
            Observation call = observe(model, task);
            long start = System.nanoTime();
            ChatResponse response;
            try {
                response = call.scoped(() -> model.chat().call(prompt));
                breaker.onSuccess(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            } catch (RuntimeException e) {
                call.stop(); // its outcome is "error"
                breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, e);
                usageLog.add(request.userId(), request.meetingId(), task, model, Outcome.ERROR, null, Duration.ofNanos(System.nanoTime() - start));
                if (isUnreachable(e)) {
                    throw new LlmUnavailableException(model.id());
                }
                // Only the type: the message of a provider may repeat parts of the prompt.
                log.warn("Model {} attempt {} failed: {}", model.id(), attempt + 1, e.getClass().getName());
                failure = "The AI model \"" + model.settings().name() + "\" reported an error. Is it installed?";
                continue;
            }
            T value = parse(response, personal, type);
            Outcome outcome = value == null ? Outcome.INVALID_ANSWER : Outcome.OK;
            call.lowCardinalityKeyValue("outcome", name(outcome)).stop();
            usageLog.add(request.userId(), request.meetingId(), task, model, outcome,
                    response.getMetadata().getUsage(), Duration.ofNanos(System.nanoTime() - start));
            if (value != null) {
                return new LlmAnswer<>(value, model.settings().name());
            }
            failure = "The AI model gave no usable answer. Please try again.";
        }
        throw new LlmFailedException(failure);
    }

    /** Only names and times. Prompts and answers must never get into a trace. */
    private Observation observe(LlmModel model, LlmTask task) {
        return Observation.createNotStarted("llm.call", observations)
                .contextualName("model " + name(task))
                .lowCardinalityKeyValue("provider", name(model.settings().provider()))
                .lowCardinalityKeyValue("model", model.settings().name())
                .lowCardinalityKeyValue("task", name(task))
                .lowCardinalityKeyValue("outcome", name(Outcome.ERROR)).start();
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** Returns null when the answer is not complete JSON of the expected form. */
    private <T> T parse(ChatResponse response, PersonalData personal, Class<T> type) {
        if (response.getResult() == null || response.getResult().getOutput().getText() == null) {
            return null;
        }
        try {
            String text = response.getResult().getOutput().getText();
            return json.readValue(personal == null ? text : personal.restore(text), type);
        } catch (JacksonException e) {
            return null;
        }
    }

    private static boolean isUnreachable(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConnectException || cause instanceof UnknownHostException
                    || cause instanceof HttpConnectTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
