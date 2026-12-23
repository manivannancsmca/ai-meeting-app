package com.nibe.meeting.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param registrationEnabled  whether new people can create an account
 * @param attemptWindow        how long sign-in attempts are counted
 * @param maxAttempts          for one account from one address
 * @param maxAttemptsPerAddress for all accounts together. A whole office can share one address
 * @param maxAttemptsPerAccount from all addresses together
 */
@Validated
@ConfigurationProperties("app.auth")
public record AuthProperties(
        @NotNull @Size(min = 32, message = "must have at least 32 characters") String jwtSecret,
        @NotNull Duration accessTokenTtl,
        @NotNull Duration refreshTokenTtl,
        boolean cookieSecure,
        boolean registrationEnabled,
        @NotNull Duration attemptWindow,
        @Min(1) int maxAttempts,
        @Min(1) int maxAttemptsPerAddress,
        @Min(1) int maxAttemptsPerAccount) {
}
