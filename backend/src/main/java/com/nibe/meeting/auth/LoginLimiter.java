package com.nibe.meeting.auth;

import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.common.Sha256;
import com.nibe.meeting.config.AuthProperties;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Limits how often somebody can try to sign in or register. The strict limit is for one account from one address.
 * If it was for the account alone, anybody could lock out a colleague by typing wrong passwords.
 */
@Component
class LoginLimiter {

    private static final Logger log = LoggerFactory.getLogger(LoginLimiter.class);

    record Attempts(int attempts, long waitSeconds) {
    }

    private final JdbcClient jdbc;
    private final AuthProperties properties;

    LoginLimiter(JdbcClient jdbc, AuthProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** Counts the attempt before the password is checked, so that many attempts at the same time do not get through. */
    void beforeLogin(String email, String address) {
        count("address " + address, properties.maxAttemptsPerAddress());
        count("account " + normalize(email), properties.maxAttemptsPerAccount());
        count(pair(email, address), properties.maxAttempts());
    }

    void beforeRegistration(String address) {
        count("address " + address, properties.maxAttemptsPerAddress());
    }

    /** After a successful sign-in, earlier typing mistakes are forgotten. */
    void afterLogin(String email, String address) {
        jdbc.sql("delete from login_attempts where key_hash = ?").param(Sha256.of(pair(email, address))).update();
    }

    @Scheduled(fixedDelayString = "PT1H")
    void deleteExpired() {
        jdbc.sql("delete from login_attempts where expires_at < now()").update();
        // A used token is kept until it expires: if it comes back, somebody may have stolen it.
        jdbc.sql("delete from refresh_tokens where expires_at < now()").update();
    }

    private void count(String key, int limit) {
        Attempts result = jdbc.sql("""
                insert into login_attempts as a (key_hash, attempts, expires_at) values (:key, 1, now() + :seconds * interval '1 second')
                on conflict (key_hash) do update set
                    attempts = case when a.expires_at < now() then 1 else a.attempts + 1 end,
                    expires_at = case when a.expires_at < now() then excluded.expires_at else a.expires_at end
                returning attempts, ceil(extract(epoch from expires_at - now()))::bigint as wait_seconds
                """).param("key", Sha256.of(key)).param("seconds", properties.attemptWindow().toSeconds())
                .query(Attempts.class).single();
        if (result.attempts() > limit) {
            log.warn("Sign-in refused: more than {} attempts for one {}", limit, key.substring(0, key.indexOf(' ')));
            long minutes = Math.max(1, (result.waitSeconds() + 59) / 60);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Please try again in "
                    + (minutes == 1 ? "one minute." : minutes + " minutes."));
        }
    }

    private static String pair(String email, String address) {
        return "account-and-address " + normalize(email) + " " + address;
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
