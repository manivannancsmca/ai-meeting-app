package com.nibe.meeting.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nibe.meeting.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Upload, background import, retry, playback and deletion. */
class FileProcessingIT extends IntegrationTest {

    private static final byte[] VIDEO = "\0\0\0\u0018ftypmp42-video-data".getBytes(StandardCharsets.ISO_8859_1);

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void importsTranscriptInBackgroundAndKeepsVersions() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");

        upload(owner, meeting, "one.txt", bytes("[00:05] Ana: First\nRavi: Second")).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");
        mvc.perform(get(meeting + "/transcript").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.segments[0].speaker").value("Ana"))
                .andExpect(jsonPath("$.segments[0].startMs").value(5000))
                .andExpect(jsonPath("$.segments[1].text").value("Second"));

        upload(owner, meeting, "two.txt", bytes("Ana: Corrected")).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");
        mvc.perform(get(meeting + "/transcript").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.segments.length()").value(1));
    }

    @Test
    void theMeetingListShowsHowFarTheNewestJobIs() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        mvc.perform(get("/api/v1/meetings").header("Authorization", owner.bearer())).andExpect(jsonPath("$.items[0].job").isEmpty());
        jdbc.update("""
                insert into processing_jobs (id, meeting_id, type, status, progress, attempts, claimed_at, next_run_at, created_at, updated_at)
                values (gen_random_uuid(), ?::uuid, 'TRANSCRIPTION', 'RUNNING', 45, 1, now(), now(), now(), now())""",
                meeting.substring(meeting.lastIndexOf('/') + 1));
        mvc.perform(get("/api/v1/meetings").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.items[0].job.status").value("RUNNING")).andExpect(jsonPath("$.items[0].job.progress").value(45));
    }

    @Test
    void rejectsBadUploads() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "tool.exe", bytes("MZ")).andExpect(status().isUnsupportedMediaType());
        upload(owner, meeting, "fake.mp4", bytes("MZ not a video")).andExpect(status().isUnsupportedMediaType());
        upload(owner, meeting, "empty.txt", new byte[0]).andExpect(status().isBadRequest());

        upload(owner, meeting, "../../a.txt", bytes("Ana: Hi")).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.name").value("a.txt"));
        upload(owner, meeting, "same content.txt", bytes("Ana: Hi")).andExpect(status().isConflict());
        try (var stored = Files.list(folder(meeting))) {
            assertThat(stored).hasSize(1);
        }
    }

    @Test
    void unreadableFileFailsWithAReasonAndWithoutRetries() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "broken.pdf", bytes("%PDF-broken")).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "FAILED");
        mvc.perform(get(meeting + "/files").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$[0].job.message").value("This PDF is damaged and cannot be read."));
        assertThat(attempts(meeting)).isEqualTo(1);
    }

    @Test
    void temporaryProblemIsRetriedAndCanBeRestarted() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "a.txt", bytes("Ana: Hi")).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");

        // Simulate unavailable storage for a waiting job.
        String key = jdbc.queryForObject("select storage_key from meeting_files where meeting_id = ?", String.class, id(meeting));
        Path file = Path.of("target/test-files").resolve(key);
        Path hidden = file.resolveSibling("hidden");
        Files.move(file, hidden);
        jdbc.update("update processing_jobs set status = 'QUEUED', attempts = 0 where file_id is not null and meeting_id = ?", id(meeting));
        awaitStatus(owner, meeting, "FAILED");
        assertThat(attempts(meeting)).isEqualTo(3);

        Files.move(hidden, file);
        UUID job = jdbc.queryForObject("select id from processing_jobs where file_id is not null and meeting_id = ?", UUID.class, id(meeting));
        mvc.perform(post("/api/v1/jobs/" + job + "/retry").header("Authorization", newUser().bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/jobs/" + job + "/retry").header("Authorization", owner.bearer()))
                .andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");
        mvc.perform(post("/api/v1/jobs/" + job + "/retry").header("Authorization", owner.bearer()))
                .andExpect(status().isConflict());
    }

    @Test
    void jobOfACrashedWorkerIsTakenOver() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "a.txt", bytes("Ana: Hi")).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");
        jdbc.update("""
                update processing_jobs set status = 'RUNNING', attempts = 1, claim_id = gen_random_uuid(),
                claimed_at = now() - interval '1 hour' where file_id is not null and meeting_id = ?
                """, id(meeting));
        awaitStatus(owner, meeting, "COMPLETED");
        assertThat(attempts(meeting)).isEqualTo(2);
    }

    @Test
    void recordingPlaysThroughASignedLinkOnly() throws Exception {
        TestUser owner = newUser();
        TestUser viewer = newUser();
        String meeting = newMeeting(owner, "Demo");
        String participant = JsonPath.read(share(owner, meeting, viewer.email(), "VIEWER")
                .andReturn().getResponse().getContentAsString(), "$.id");
        String fileId = JsonPath.read(upload(owner, meeting, "call.mp4", VIDEO).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.job").doesNotExist()).andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(post("/api/v1/files/" + fileId + "/link").header("Authorization", newUser().bearer()))
                .andExpect(status().isNotFound());
        String url = JsonPath.read(mvc.perform(post("/api/v1/files/" + fileId + "/link")
                .header("Authorization", viewer.bearer())).andReturn().getResponse().getContentAsString(), "$.url");

        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().bytes(VIDEO))
                .andExpect(header().string("Content-Type", "video/mp4"));
        mvc.perform(get(url).header("Range", "bytes=4-7")).andExpect(status().isPartialContent())
                .andExpect(content().string("ftyp"));
        mvc.perform(get(url.replaceAll("expires=\\d+", "expires=9999999999"))).andExpect(status().isForbidden());
        mvc.perform(get(url.replace(fileId, UUID.randomUUID().toString()))).andExpect(status().isForbidden());

        mvc.perform(delete(meeting + "/participants/" + participant).header("Authorization", owner.bearer()));
        mvc.perform(get(url)).andExpect(status().isNotFound());
    }

    @Test
    void deletingAMeetingRemovesItsFiles() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "call.mp4", VIDEO).andExpect(status().isAccepted());
        upload(owner, meeting, "a.txt", bytes("Ana: Hi")).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");
        assertThat(folder(meeting)).exists();
        mvc.perform(delete(meeting).header("Authorization", owner.bearer())).andExpect(status().isNoContent());
        assertThat(folder(meeting)).doesNotExist();
    }

    private int attempts(String meeting) {
        return jdbc.queryForObject("select attempts from processing_jobs where file_id is not null and meeting_id = ?", Integer.class, id(meeting));
    }

    private static UUID id(String meeting) {
        return UUID.fromString(meeting.substring(meeting.lastIndexOf('/') + 1));
    }

    private static Path folder(String meeting) {
        return Path.of("target/test-files", id(meeting).toString());
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
