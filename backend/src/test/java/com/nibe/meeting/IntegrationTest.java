package com.nibe.meeting;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Base class: the full application against a real PostgreSQL, started once and shared by all tests. */
@SpringBootTest(properties = {
    "app.auth.jwt-secret=test-secret-test-secret-test-secret!",
    "app.auth.cookie-secure=true",
    "app.storage.root=target/test-files",
    "API_DOCS_ENABLED=false", // these four would otherwise come from the .env of the developer
    "REGISTRATION_ENABLED=true",
    "NOTES_PART_BYTES=6000",
    "DAILY_TOKENS_PER_USER=500000",
    "app.jobs.poll-interval=100ms",
    "app.jobs.retry-delay=50ms",
    "app.jobs.postpone-delay=50ms",
    "app.speech.provider=fake",
    "app.speech.url=http://localhost:1", // tests never talk to a running service
    "app.llm.ollama-url=http://localhost:1",
    "app.monitoring.interval=200ms",
    "management.server.port=${server.port}",
    "management.prometheus.metrics.export.enabled=true" // off in tests by default
})
@AutoConfigureMockMvc
@Import(IntegrationTest.DifferentAddresses.class)
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:1.0.0-pg18").asCompatibleSubstituteFor("postgres"));

    static {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC")); // same as MeetingApplication.main
        POSTGRES.start();
    }

    /** Each request comes from another address, unless a test says otherwise. All tests together would exceed the login limit. */
    @TestConfiguration
    static class DifferentAddresses {

        @Bean
        MockMvcBuilderCustomizer addresses() {
            AtomicInteger last = new AtomicInteger();
            return builder -> builder.defaultRequest(get("/").with(request -> {
                request.setRemoteAddr("198.51.100." + last.incrementAndGet());
                return request;
            }));
        }
    }

    protected static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    /** A registered user as seen by tests. */
    protected record TestUser(String email, String bearer) {
    }

    @Autowired
    protected MockMvc mvc;

    protected TestUser newUser() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String body = mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(
                "{\"displayName\":\"Test User\",\"email\":\"%s\",\"password\":\"long-enough-pass\"}".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new TestUser(email, "Bearer " + JsonPath.read(body, "$.accessToken"));
    }

    /** Creates a meeting and returns its path, for example /api/v1/meetings/123. */
    protected String newMeeting(TestUser owner, String title) throws Exception {
        String body = mvc.perform(post("/api/v1/meetings").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"%s\",\"meetingDate\":\"2026-12-01\"}".formatted(title)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return "/api/v1/meetings/" + JsonPath.read(body, "$.id");
    }

    protected ResultActions share(TestUser owner, String meeting, String email, String access) throws Exception {
        return mvc.perform(post(meeting + "/participants").header("Authorization", owner.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"access\":\"%s\"}".formatted(email, access)));
    }

    protected ResultActions upload(TestUser user, String meeting, String name, byte[] content) throws Exception {
        return mvc.perform(multipart(meeting + "/files")
                .file(new MockMultipartFile("file", name, null, content))
                .header("Authorization", user.bearer()));
    }

    /** Waits until the newest file of the meeting has this processing status. */
    protected void awaitStatus(TestUser user, String meeting, String expected) {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                mvc.perform(get(meeting + "/files").header("Authorization", user.bearer()))
                        .andExpect(jsonPath("$[0].job.status").value(expected)));
    }
}
