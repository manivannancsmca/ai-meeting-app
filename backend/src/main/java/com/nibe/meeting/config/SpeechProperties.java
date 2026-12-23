package com.nibe.meeting.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param provider    which {@link com.nibe.meeting.speech.SpeechToTextProvider} to use
 * @param url         address of the Faster-Whisper service
 * @param readTimeout longest silence of the service before the attempt is given up
 */
@Validated
@ConfigurationProperties("app.speech")
public record SpeechProperties(@NotBlank String provider, @NotNull URI url, @NotNull Duration readTimeout) {
}
