package com.nibe.meeting.llm;

import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Stores and counts tokens, time and estimated cost of each call. Never prompts or answers. */
@Repository
public class LlmUsageLog {

    enum Outcome {
        OK,
        INVALID_ANSWER,
        ERROR
    }

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final JdbcClient jdbc;
    private final MeterRegistry meters;

    public LlmUsageLog(JdbcClient jdbc, MeterRegistry meters, LlmModels models) {
        this.jdbc = jdbc;
        this.meters = meters;
        models.all().forEach(model -> {
            for (LlmTask task : LlmTask.values()) {
                count(task, model, 0, 0, BigDecimal.ZERO); // shows 0 instead of nothing
            }
        });
    }

    /** @param usage null when the call failed */
    void add(UUID userId, UUID meetingId, LlmTask task, LlmModel model, Outcome outcome, Usage usage, Duration duration) {
        int input = usage == null || usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
        int output = usage == null || usage.getCompletionTokens() == null ? 0 : usage.getCompletionTokens();
        BigDecimal cost = cost(model.settings(), input, output);
        count(task, model, input, output, cost);
        // The user or the meeting may have been deleted while the model was working.
        jdbc.sql("""
                insert into llm_usage_logs (id, user_id, meeting_id, task, provider, model, outcome, input_tokens,
                                            output_tokens, cost_usd, duration_ms, created_at)
                values (?, (select id from users where id = ?), (select id from meetings where id = ?), ?, ?, ?, ?, ?, ?, ?, ?, now())
                """).params(UUID.randomUUID(), userId, meetingId, task.name(), model.settings().provider().name(),
                model.settings().name(), outcome.name(), input, output, cost,
                duration.toMillis()).update();
    }

    private void count(LlmTask task, LlmModel model, int input, int output, BigDecimal cost) {
        String name = model.settings().name();
        String taskName = task.name().toLowerCase(Locale.ROOT);
        meters.counter("llm.tokens", "model", name, "task", taskName, "direction", "input").increment(input);
        meters.counter("llm.tokens", "model", name, "task", taskName, "direction", "output").increment(output);
        meters.counter("llm.cost.dollars", "model", name).increment(cost.doubleValue());
    }

    static BigDecimal cost(LlmProperties.Model model, int inputTokens, int outputTokens) {
        return model.inputPrice().multiply(BigDecimal.valueOf(inputTokens))
                .add(model.outputPrice().multiply(BigDecimal.valueOf(outputTokens)))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
    }
}
