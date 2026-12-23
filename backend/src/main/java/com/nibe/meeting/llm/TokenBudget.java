package com.nibe.meeting.llm;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Limits how many tokens one user can use in a day. A day starts at midnight UTC. The size of an answer is only known
 * afterwards, so the last request of a day can go over the limit.
 */
@Component
public class TokenBudget {

    private final JdbcClient jdbc;
    private final long limit;

    public TokenBudget(JdbcClient jdbc, LlmProperties properties) {
        this.jdbc = jdbc;
        this.limit = properties.dailyTokensPerUser();
    }

    /** @throws LlmBudgetException when the user has nothing left for today */
    void check(UUID userId) {
        if (limit > 0 && usedToday(userId) >= limit) {
            throw new LlmBudgetException(String.format(Locale.ENGLISH,
                    "The daily AI budget of %,d tokens is used up. It starts again in %s.", limit, untilTomorrow(Instant.now())));
        }
    }

    public BudgetState stateOf(UUID userId) {
        return new BudgetState(limit, usedToday(userId), tomorrow(Instant.now()));
    }

    private long usedToday(UUID userId) {
        return jdbc.sql("""
                select coalesce(sum(input_tokens + output_tokens), 0) from llm_usage_logs
                where user_id = ? and created_at >= date_trunc('day', now(), 'UTC')
                """).params(userId).query(Long.class).single();
    }

    private static Instant tomorrow(Instant now) {
        return now.truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS);
    }

    /** Not a time of day, because the server does not know the time zone of the user. */
    static String untilTomorrow(Instant now) {
        long minutes = Duration.between(now, tomorrow(now)).toMinutes();
        return minutes < 60 ? "less than an hour" : minutes < 90 ? "about 1 hour" : "about " + Math.round(minutes / 60.0) + " hours";
    }
}
