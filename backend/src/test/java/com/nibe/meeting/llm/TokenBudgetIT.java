package com.nibe.meeting.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nibe.meeting.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** Who pays for the language model, and what happens when nothing is left. Each call of the fake model uses 1100 tokens. */
class TokenBudgetIT extends IntegrationTest {

    private static final int LIMIT = 500_000;
    private static final String USED_UP = "The daily AI budget of 500,000 tokens is used up. It starts again in ";
    private static final int CALLS_FOR_NOTES = 4;

    @Autowired
    JdbcTemplate jdbc;

    private TestUser owner;
    private String meeting;

    @BeforeEach
    void prepare() throws Exception {
        owner = newUser();
        meeting = newMeeting(owner, "Demo");
    }

    @AfterEach
    void reset() {
        FakeLlm.reset();
    }

    @Test
    void questionsCountForThePersonWhoAsks() throws Exception {
        uploadTranscript(owner);
        awaitNotes();
        TestUser viewer = newUser();
        share(owner, meeting, viewer.email(), "VIEWER").andExpect(status().is2xxSuccessful());
        ask(viewer).andExpect(status().isOk());
        assertThat(calls(viewer)).isEqualTo(1);
        assertThat(calls(owner)).isEqualTo(CALLS_FOR_NOTES);

        budget(viewer).andExpect(jsonPath("$.limit").value(LIMIT)).andExpect(jsonPath("$.used").value(1100));

        use(viewer, LIMIT, "now()");
        ask(viewer).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.detail").value(startsWith(USED_UP)));
        assertThat(calls(viewer)).isEqualTo(1);
        budget(viewer).andExpect(jsonPath("$.used").value(LIMIT + 1100));
        ask(owner).andExpect(status().isOk());
    }

    @Test
    void everyDayStartsWithAFullBudget() throws Exception {
        uploadTranscript(owner);
        awaitNotes();
        use(owner, LIMIT, "date_trunc('day', now(), 'UTC') - interval '1 second'");
        budget(owner).andExpect(jsonPath("$.used").value(CALLS_FOR_NOTES * 1100)).andExpect(jsonPath("$.startsAgainAt").value(endsWith("T00:00:00Z")));
        ask(owner).andExpect(status().isOk());
    }

    @Test
    void notesCountForThePersonWhoStartedThem() throws Exception {
        TestUser editor = newUser();
        share(owner, meeting, editor.email(), "EDITOR").andExpect(status().is2xxSuccessful());
        uploadTranscript(editor);
        awaitNotes();
        assertThat(calls(editor)).isEqualTo(CALLS_FOR_NOTES);
        assertThat(calls(owner)).isZero();

        mvc.perform(post(meeting + "/summaries").header("Authorization", owner.bearer())).andExpect(status().isAccepted());
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(calls(owner)).isEqualTo(CALLS_FOR_NOTES));
        assertThat(calls(editor)).isEqualTo(CALLS_FOR_NOTES);
    }

    @Test
    void notesWaitForTheNextDayAndContinueWhereTheyStopped() throws Exception {
        use(owner, LIMIT - 1, "now()"); // enough for one more call
        uploadTranscript(owner);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> current()
                .andExpect(jsonPath("$.job.status").value("QUEUED")).andExpect(jsonPath("$.job.message").value(startsWith(USED_UP))));
        assertThat(calls(owner)).isEqualTo(1);

        jdbc.update("update llm_usage_logs set created_at = created_at - interval '1 day' where user_id = ?::uuid", id(owner));
        jdbc.update("update processing_jobs set next_run_at = now() where type = 'MEETING_NOTES' and meeting_id = ?::uuid", meetingId());
        awaitNotes();
        assertThat(calls(owner)).isEqualTo(CALLS_FOR_NOTES); // the first answer was not paid twice
    }

    @Test
    void anotherPersonCanContinueWaitingNotes() throws Exception {
        TestUser editor = newUser();
        share(owner, meeting, editor.email(), "EDITOR").andExpect(status().is2xxSuccessful());
        use(owner, LIMIT, "now()");
        uploadTranscript(owner);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> current().andExpect(jsonPath("$.job.message").value(startsWith(USED_UP))));
        upload(editor, meeting, "b.txt", "Ana: The database migration was moved to March.".getBytes(StandardCharsets.UTF_8));
        awaitNotes();
        assertThat(calls(owner)).isZero();
        assertThat(calls(editor)).isEqualTo(CALLS_FOR_NOTES);
    }

    private void uploadTranscript(TestUser user) throws Exception {
        upload(user, meeting, "a.txt", "Ana: The database migration must be finished soon.".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().is2xxSuccessful());
    }

    /** Pretends that the user has used tokens before. */
    private void use(TestUser user, int tokens, String time) {
        jdbc.update("""
                insert into llm_usage_logs (id, user_id, task, provider, model, outcome, input_tokens, output_tokens, cost_usd, duration_ms, created_at)
                values (gen_random_uuid(), ?::uuid, 'ANSWER', 'OLLAMA', 'earlier', 'OK', ?, 0, 0, 0, %s)""".formatted(time), id(user), tokens);
    }

    private int calls(TestUser user) {
        return jdbc.queryForObject("select count(*) from llm_usage_logs where user_id = ?::uuid and model = 'fake-llm'", Integer.class, id(user));
    }

    private void awaitNotes() {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(100)).untilAsserted(() -> {
            current().andExpect(jsonPath("$.summary.versionNumber").value(1));
            assertThat(jdbc.queryForObject("select count(*) from processing_jobs where status <> 'COMPLETED' and meeting_id = ?::uuid", Integer.class, meetingId())).isZero();
        });
    }

    private ResultActions current() throws Exception {
        return mvc.perform(get(meeting + "/summaries/current").header("Authorization", owner.bearer()));
    }

    private ResultActions ask(TestUser user) throws Exception {
        return mvc.perform(post("/api/v1/assistant/questions").header("Authorization", user.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"Is the database migration finished?\",\"meetingId\":\"%s\"}".formatted(meetingId())));
    }

    private ResultActions budget(TestUser user) throws Exception {
        return mvc.perform(get("/api/v1/assistant/budget").header("Authorization", user.bearer())).andExpect(status().isOk());
    }

    private String id(TestUser user) {
        return jdbc.queryForObject("select id::text from users where email = ?", String.class, user.email());
    }

    private String meetingId() {
        return meeting.substring(meeting.lastIndexOf('/') + 1);
    }
}
