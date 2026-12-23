package com.nibe.meeting.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nibe.meeting.IntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

class AuthFlowIT extends IntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired
    JdbcTemplate jdbc;

    private final String email = UUID.randomUUID() + "@example.com";

    @Test
    void registeredUserCanReadOwnProfileAndGetsAWorkspace() throws Exception {
        MvcResult result = register(email, PASSWORD);
        String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");

        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.roles[0]").value("USER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        Integer workspaces = jdbc.queryForObject("""
                select count(*) from workspace_members m join users u on u.id = m.user_id where u.email = ?
                """, Integer.class, email);
        assertThat(workspaces).isEqualTo(1);
    }

    @Test
    void refreshCookieIsProtected() throws Exception {
        String header = register(email, PASSWORD).getResponse().getHeader("Set-Cookie");
        assertThat(header).contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/v1/auth");
    }

    @Test
    void protectedEndpointRejectsMissingAndForgedTokens() throws Exception {
        mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer a.b.c"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginIgnoresEmailCaseAndHidesWhichPartWasWrong() throws Exception {
        register(email, PASSWORD);

        login(email.toUpperCase(), PASSWORD, 200);
        String wrongPassword = login(email, "wrong-password", 401);
        String unknownEmail = login("nobody@example.com", PASSWORD, 401);
        assertThat(wrongPassword).isEqualTo(unknownEmail);

        // The audit entry must survive although the request failed.
        Integer failures = jdbc.queryForObject("""
                select count(*) from audit_logs a join users u on u.id = a.user_id
                where u.email = ? and a.action = 'LOGIN_FAILED'
                """, Integer.class, email);
        assertThat(failures).isEqualTo(1);
    }

    @Test
    void duplicateEmailAndInvalidInputAreRejected() throws Exception {
        register(email, PASSWORD);
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registerJson(email, PASSWORD))).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registerJson("not-an-email", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void reusedRefreshTokenEndsAllSessions() throws Exception {
        Cookie first = register(email, PASSWORD).getResponse().getCookie(AuthController.REFRESH_COOKIE);
        Cookie second = refresh(first, 200);

        refresh(first, 401);
        refresh(second, 401);
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        Cookie cookie = register(email, PASSWORD).getResponse().getCookie(AuthController.REFRESH_COOKIE);
        mvc.perform(post("/api/v1/auth/logout").cookie(cookie)).andExpect(status().isNoContent());
        refresh(cookie, 401);
    }

    private MvcResult register(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registerJson(email, password))).andExpect(status().isCreated()).andReturn();
    }

    private String login(String email, String password, int expectedStatus) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
    }

    private Cookie refresh(Cookie cookie, int expectedStatus) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").cookie(cookie))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse()
                .getCookie(AuthController.REFRESH_COOKIE);
    }

    private static String registerJson(String email, String password) {
        return "{\"displayName\":\"Test User\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    }
}
