package com.nibe.meeting.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nibe.meeting.IntegrationTest;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** Limits of the default configuration: 5 for an account from one address, 50 for an address. */
class LoginLimitIT extends IntegrationTest {

    private static final String PASSWORD = "long-enough-pass";

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void guessingIsStoppedButOnlyFromThatAddress() throws Exception {
        String email = newUser().email();
        for (int i = 0; i < 5; i++) {
            login(email, "wrong-password", "192.0.2.1").andExpect(status().isUnauthorized());
        }
        // Also the right password does not help now, otherwise guessing could go on.
        login(email.toUpperCase(), PASSWORD, "192.0.2.1").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(Matchers.startsWith("Too many attempts. Please try again in 15 minutes")));
        login(email, PASSWORD, "192.0.2.2").andExpect(status().isOk());

        jdbc.update("update login_attempts set expires_at = now() - interval '1 second'");
        login(email, PASSWORD, "192.0.2.1").andExpect(status().isOk());
    }

    @Test
    void aSuccessfulLoginForgetsMistakes() throws Exception {
        String email = newUser().email();
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 4; i++) {
                login(email, "wrong-password", "192.0.2.3").andExpect(status().isUnauthorized());
            }
            login(email, PASSWORD, "192.0.2.3").andExpect(status().isOk());
        }
    }

    @Test
    void oneAddressCannotTryManyAccountsOrRegisterWithoutEnd() throws Exception {
        for (int i = 0; i < 50; i++) {
            login(UUID.randomUUID() + "@example.com", PASSWORD, "192.0.2.4").andExpect(status().isUnauthorized());
        }
        login(newUser().email(), PASSWORD, "192.0.2.4").andExpect(status().isTooManyRequests());
        mvc.perform(post("/api/v1/auth/register").with(from("192.0.2.4")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"A\",\"email\":\"%s@example.com\",\"password\":\"%s\"}".formatted(UUID.randomUUID(), PASSWORD)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void addressesAndEmailsAreNotStoredAsText() throws Exception {
        login("somebody@example.com", PASSWORD, "192.0.2.5");
        assertThat(jdbc.queryForList("select key_hash from login_attempts", String.class))
                .isNotEmpty().allMatch(key -> key.matches("[0-9a-f]{64}"));
    }

    @Test
    void apiDocumentationCanBeSwitchedOff() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().isNotFound());
    }

    private ResultActions login(String email, String password, String address) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(from(address)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }
}
