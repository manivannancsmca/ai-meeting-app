package com.nibe.meeting.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nibe.meeting.IntegrationTest;
import com.nibe.meeting.llm.FakeLlm;
import com.nibe.meeting.speech.FakeSpeechProvider;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** What happens to a meeting after its notes were written: corrections, versions, archive, deleted files. */
class LifecycleIT extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    FakeSpeechProvider speech;

    private TestUser owner;
    private String title;
    private String meeting;

    @BeforeEach
    void prepare() throws Exception {
        owner = newUser();
        title = "Meeting " + UUID.randomUUID();
        meeting = newMeeting(owner, title);
    }

    @AfterEach
    void reset() {
        FakeLlm.reset();
    }

    @Test
    void aCorrectionOnlyProcessesWhatChanged() throws Exception {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            text.append("Ana: Line number ").append(i * 7919).append(" about the planning of the next release and its open topics.\n");
        }
        uploadTranscript("long.txt", text.toString());
        awaitNotes(1);
        awaitIndexed(1);
        int firstCalls = modelCalls();
        long firstVectors = FakeLlm.embedded(title);
        assertThat(firstCalls).isGreaterThanOrEqualTo(3 * 3 + 1);

        correct(1, "[5].id", "\"text\":\"Something else was said here.\"").andExpect(jsonPath("$.versionNumber").value(2));
        awaitIndexed(2);
        assertThat(FakeLlm.embedded(title) - firstVectors).isBetween(1L, 10L);
        assertThat(chunks()).isGreaterThan(20);
        assertThat(modelCalls()).as("notes wait for the user").isEqualTo(firstCalls);

        send(post(meeting + "/summaries"), owner, null).andExpect(status().isAccepted());
        awaitNotes(2);
        // One part of the transcript with its three questions. The overview is the same request as before.
        assertThat(modelCalls() - firstCalls).isEqualTo(3);

        // Asking again without a correction is a wish for a new attempt.
        int calls = modelCalls();
        send(post(meeting + "/summaries"), owner, null).andExpect(status().isAccepted());
        awaitNotes(3);
        assertThat(modelCalls() - calls).isEqualTo(firstCalls);
        assertThat(jdbc.queryForObject("select count(*) from meeting_notes_cache where meeting_id = ?::uuid", Integer.class, id())).isEqualTo(firstCalls);
        send(get(meeting + "/summaries"), owner, null).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].versionNumber").value(3)).andExpect(jsonPath("$[0].transcriptVersion").value(2))
                .andExpect(jsonPath("$[2].transcriptVersion").value(1)).andExpect(jsonPath("$[2].model").value("fake-llm"));
    }

    @Test
    void theSameTextIsNotProcessedAgain() throws Exception {
        uploadTranscript("a.txt", "Ana: Hello\nRavi: Hi");
        awaitNotes(1);
        awaitIndexed(1);
        int jobs = jobs();
        uploadTranscript("b.txt", "Ana:   Hello\n\nRavi: Hi\n"); // another file with the same content
        send(get(meeting + "/transcript"), owner, null).andExpect(jsonPath("$.versionNumber").value(1));
        correct(1, "[0].id", "\"text\":\"Hello\"").andExpect(jsonPath("$.versionNumber").value(1));
        assertThat(jobs()).isEqualTo(jobs + 1); // only the import itself
    }

    @Test
    void earlierVersionsCanBeComparedAndRestored() throws Exception {
        uploadTranscript("a.txt", "[00:05] Ana: Hello\n[00:07] Ravi: Hi\n[00:09] Ana: Bye");
        correct(1, "[1].id", "\"text\":\"Good morning\"").andExpect(status().isOk());
        String versions = meeting + "/transcript/versions";
        send(get(versions + "/2"), owner, null).andExpect(jsonPath("$.lines.length()").value(4))
                .andExpect(jsonPath("$.lines[0].change").isEmpty())
                .andExpect(jsonPath("$.lines[1].change").value("REMOVED")).andExpect(jsonPath("$.lines[1].text").value("Hi"))
                .andExpect(jsonPath("$.lines[2].change").value("ADDED")).andExpect(jsonPath("$.lines[2].startMs").value(7000));
        send(get(versions + "/1"), owner, null).andExpect(jsonPath("$.lines.length()").value(3))
                .andExpect(jsonPath("$.lines[1].change").isEmpty());

        send(post(versions + "/1/restore"), owner, null).andExpect(jsonPath("$.versionNumber").value(3))
                .andExpect(jsonPath("$.segments[1].text").value("Hi")).andExpect(jsonPath("$.segments[1].startMs").value(7000));
        send(post(versions + "/3/restore"), owner, null).andExpect(jsonPath("$.versionNumber").value(3)); // already current
        send(get(versions), owner, null).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].origin").value("RESTORE")).andExpect(jsonPath("$[0].restoredVersion").value(1))
                .andExpect(jsonPath("$[1].origin").value("EDIT")).andExpect(jsonPath("$[1].createdBy").value("Test User"))
                .andExpect(jsonPath("$[2].createdBy").isEmpty()).andExpect(jsonPath("$[2].fileName").value("a.txt"));
        awaitIndexed(3);
        send(get(versions + "/9"), owner, null).andExpect(status().isNotFound());
    }

    @Test
    void anArchivedMeetingIsHiddenButNotLost() throws Exception {
        uploadTranscript("a.txt", "Ana: The database migration is finished.");
        awaitIndexed(1);
        TestUser editor = newUser();
        share(owner, meeting, editor.email(), "EDITOR");
        send(put(meeting + "/archive"), editor, null).andExpect(status().isForbidden());
        send(put(meeting + "/archive"), newUser(), null).andExpect(status().isNotFound());
        send(put(meeting + "/archive"), owner, null).andExpect(jsonPath("$.archived").value(true));

        for (TestUser user : List.of(owner, editor)) {
            send(get("/api/v1/meetings"), user, null).andExpect(jsonPath("$.totalItems").value(0));
            send(get("/api/v1/meetings?archived=true"), user, null).andExpect(jsonPath("$.items[0].title").value(title));
        }
        send(get("/api/v1/meetings?archived=true"), newUser(), null).andExpect(jsonPath("$.totalItems").value(0));
        send(get(meeting + "/transcript"), editor, null).andExpect(status().isOk());
        ask(null).andExpect(jsonPath("$.searched").value("0 meetings"));
        ask("\"" + id() + "\"").andExpect(jsonPath("$.searched").value("this meeting"));

        send(delete(meeting + "/archive"), editor, null).andExpect(status().isForbidden());
        send(delete(meeting + "/archive"), owner, null).andExpect(jsonPath("$.archived").value(false));
        ask(null).andExpect(jsonPath("$.searched").value("1 meeting"));
    }

    @Test
    void deletingAFileKeepsItsTranscript() throws Exception {
        String file = uploadTranscript("a.txt", "Ana: Hello");
        awaitNotes(1);
        send(delete("/api/v1/files/" + file), owner, null).andExpect(status().isNoContent());
        send(delete("/api/v1/files/" + file), owner, null).andExpect(status().isNotFound());
        send(get(meeting + "/files"), owner, null).andExpect(jsonPath("$.length()").value(0));
        try (var stored = Files.list(Path.of("target/test-files", id()))) {
            assertThat(stored).isEmpty();
        }
        send(get(meeting + "/transcript"), owner, null).andExpect(jsonPath("$.segments[0].text").value("Hello"))
                .andExpect(jsonPath("$.sourceFileId").isEmpty());

        // The transcript is still there, so a recording must not replace it without being asked.
        jdbc.update("update processing_jobs set status = 'FAILED' where meeting_id = ?::uuid", id());
        upload(owner, meeting, "call.mp4", recording("a")).andExpect(status().isAccepted());
        send(get(meeting + "/files"), owner, null).andExpect(jsonPath("$[0].job").isEmpty());
        uploadTranscript("a.txt", "Ana: Hello"); // the same file is accepted again
    }

    @Test
    void deletingARecordingStopsItsTranscription() throws Exception {
        speech.endlessWorkStopped = false;
        String file = JsonPath.read(body(upload(owner, meeting, "call.mp4", recording("endless"))), "$.id");
        awaitStatus(owner, meeting, "RUNNING");
        send(delete("/api/v1/files/" + file), owner, null).andExpect(status().isNoContent());
        await().untilAsserted(() -> assertThat(speech.endlessWorkStopped).isTrue());
        assertThat(jobs()).isZero();
        send(get(meeting + "/transcript"), owner, null).andExpect(status().isNoContent());
    }

    @Test
    void accessRulesApply() throws Exception {
        TestUser editor = newUser();
        TestUser viewer = newUser();
        TestUser stranger = newUser();
        share(owner, meeting, editor.email(), "EDITOR");
        share(owner, meeting, viewer.email(), "VIEWER");
        String ownersFile = uploadTranscript("a.txt", "Ana: Hello");
        awaitNotes(1);
        for (String path : List.of("/transcript/versions", "/transcript/versions/1", "/summaries")) {
            mvc.perform(get(meeting + path)).andExpect(status().isUnauthorized());
            send(get(meeting + path), stranger, null).andExpect(status().isNotFound());
            send(get(meeting + path), viewer, null).andExpect(status().isOk());
        }
        send(post(meeting + "/transcript/versions/1/restore"), stranger, null).andExpect(status().isNotFound());
        send(post(meeting + "/transcript/versions/1/restore"), viewer, null).andExpect(status().isForbidden());
        send(post(meeting + "/transcript/versions/1/restore"), editor, null).andExpect(status().isOk());

        String editorsFile = JsonPath.read(body(upload(editor, meeting, "b.txt", bytes("Ana: Hello again"))), "$.id");
        send(get(meeting + "/files"), editor, null).andExpect(jsonPath("$[0].canDelete").value(true)).andExpect(jsonPath("$[1].canDelete").value(false));
        send(get(meeting + "/files"), viewer, null).andExpect(jsonPath("$[0].canDelete").value(false));
        mvc.perform(delete("/api/v1/files/" + ownersFile)).andExpect(status().isUnauthorized());
        send(delete("/api/v1/files/" + ownersFile), stranger, null).andExpect(status().isNotFound());
        send(delete("/api/v1/files/" + ownersFile), viewer, null).andExpect(status().isForbidden());
        send(delete("/api/v1/files/" + ownersFile), editor, null).andExpect(status().isForbidden());
        send(delete("/api/v1/files/" + editorsFile), editor, null).andExpect(status().isNoContent());
    }

    private String uploadTranscript(String name, String text) throws Exception {
        String file = JsonPath.read(body(upload(owner, meeting, name, bytes(text)).andExpect(status().isAccepted())), "$.id");
        awaitStatus(owner, meeting, "COMPLETED");
        return file;
    }

    private ResultActions correct(int version, String segment, String change) throws Exception {
        String transcript = body(send(get(meeting + "/transcript"), owner, null));
        String speaker = JsonPath.read(transcript, "$.segments" + segment.replace(".id", ".speaker"));
        return send(patch(meeting + "/transcript"), owner, "{\"baseVersion\":%d,\"edits\":[{\"segmentId\":\"%s\",\"speaker\":\"%s\",%s}]}"
                .formatted(version, JsonPath.read(transcript, "$.segments" + segment), speaker, change));
    }

    private ResultActions ask(String meetingId) throws Exception {
        return send(post("/api/v1/assistant/questions"), owner,
                "{\"question\":\"Is the database migration finished?\",\"meetingId\":%s}".formatted(meetingId)).andExpect(status().isOk());
    }

    private void awaitNotes(int version) {
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                send(get(meeting + "/summaries/current"), owner, null).andExpect(jsonPath("$.summary.versionNumber").value(version)));
    }

    private void awaitIndexed(int version) {
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(jdbc.queryForObject("""
                select count(*) from transcript_chunks c join transcript_versions v on v.id = c.version_id
                where v.meeting_id = ?::uuid and v.version_number = ?""", Integer.class, id(), version)).isPositive());
    }

    private int chunks() {
        return jdbc.queryForObject("select count(*) from transcript_chunks c join transcript_versions v on v.id = c.version_id where v.meeting_id = ?::uuid",
                Integer.class, id());
    }

    private int modelCalls() {
        return jdbc.queryForObject("select count(*) from llm_usage_logs where meeting_id = ?::uuid", Integer.class, id());
    }

    private int jobs() {
        return jdbc.queryForObject("select count(*) from processing_jobs where meeting_id = ?::uuid", Integer.class, id());
    }

    private ResultActions send(MockHttpServletRequestBuilder request, TestUser user, String json) throws Exception {
        request.header("Authorization", user.bearer());
        return mvc.perform(json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] recording(String behaviour) {
        return ("\0\0\0\u0018ftypmp42-" + behaviour).getBytes(StandardCharsets.ISO_8859_1);
    }

    private String id() {
        return meeting.substring(meeting.lastIndexOf('/') + 1);
    }
}
