package com.nibe.meeting.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.config.AuthProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RegistrationSwitchTest {

    @Test
    void nobodyCanRegisterWhenItIsSwitchedOff() {
        var properties = new AuthProperties("x".repeat(32), Duration.ofMinutes(1), Duration.ofDays(1), true, false,
                Duration.ofMinutes(1), 1, 1, 1);
        assertThatThrownBy(() -> new AuthController(null, properties, null).register(null, null))
                .isInstanceOf(ApiException.class).hasMessageContaining("New accounts cannot be created");
    }
}
