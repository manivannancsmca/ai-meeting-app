package com.nibe.meeting.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param pollInterval      how often the worker looks for new jobs
 * @param retryDelay        wait before the second attempt; later waits are longer
 * @param postponeDelay     wait before asking again for something that is not available yet
 * @param heartbeatInterval how often a running job is marked as alive
 * @param claimTimeout      a job without heartbeat for this long is assumed lost, for example after a crash
 * @param maxAttempts       attempts before a job fails
 */
@Validated
@ConfigurationProperties("app.jobs")
public record JobProperties(
        @NotNull Duration pollInterval,
        @NotNull Duration retryDelay,
        @NotNull Duration postponeDelay,
        @NotNull Duration heartbeatInterval,
        @NotNull Duration claimTimeout,
        @Min(1) int maxAttempts) {
}
