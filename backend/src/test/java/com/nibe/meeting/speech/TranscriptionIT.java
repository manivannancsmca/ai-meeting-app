package com.nibe.meeting.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nibe.meeting.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Automatic transcription and the correction of transcripts. */
class TranscriptionIT extends IntegrationTest {

    @Autowired
    FakeSpeechProvider speech;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void transcribesARecordingAndCorrectsItAsANewVersion() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "call.mp4", recording("a")).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");
        transcript(owner, meeting).andExpect(jsonPath("$.origin").value("SPEECH"))
                .andExpect(jsonPath("$.language").value("en"))
                .andExpect(jsonPath("$.segments[1].speaker").isEmpty())
                .andExpect(jsonPath("$.segments[1].confidence").value(0.4));

        List<String> ids = segmentIds(owner, meeting);
        String edits = """
                {"baseVersion":1,"edits":[
                  {"segmentId":"%s","speaker":" Ana "},
                  {"segmentId":"%s","speaker":"Ravi","text":"We ship on Friday."},
                  {"segmentId":"%s","removed":true}]}""".formatted(ids.toArray());
        correct(owner, meeting, edits).andExpect(status().isOk()).andExpect(jsonPath("$.versionNumber").value(2));
        transcript(owner, meeting).andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.origin").value("EDIT"))
                .andExpect(jsonPath("$.segments.length()").value(2))
                .andExpect(jsonPath("$.segments[0].speaker").value("Ana"))
                .andExpect(jsonPath("$.segments[0].confidence").value(0.95))
                .andExpect(jsonPath("$.segments[1].text").value("We ship on Friday."))
                .andExpect(jsonPath("$.segments[1].startMs").value(1500))
                .andExpect(jsonPath("$.segments[1].confidence").isEmpty());
        assertThat(jdbc.queryForList("""
                select s.text from transcript_segments s join transcript_versions v on v.id = s.version_id
                where v.meeting_id = ?::uuid and v.version_number = 1 order by s.position
                """, String.class, id(meeting))).containsExactly("Good morning.", "We ship on Fryday.", "Uh.");

        // Somebody else still has version 1 open.
        correct(owner, meeting, edits).andExpect(status().isConflict());
    }

    @Test
    void refusesInvalidAndForbiddenCorrections() throws Exception {
        TestUser owner = newUser();
        TestUser viewer = newUser();
        TestUser editor = newUser();
        String meeting = newMeeting(owner, "Demo");
        share(owner, meeting, viewer.email(), "VIEWER");
        share(owner, meeting, editor.email(), "EDITOR");
        upload(owner, meeting, "a.txt", "Ana: Hi".getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, meeting, "COMPLETED");
        String line = segmentIds(owner, meeting).getFirst();
        String valid = "{\"baseVersion\":1,\"edits\":[{\"segmentId\":\"%s\",\"speaker\":\"Bo\"}]}".formatted(line);

        mvc.perform(patch(meeting + "/transcript").contentType(MediaType.APPLICATION_JSON).content(valid))
                .andExpect(status().isUnauthorized());
        correct(newUser(), meeting, valid).andExpect(status().isNotFound());
        correct(viewer, meeting, valid).andExpect(status().isForbidden());
        correct(owner, meeting, valid.replace("\"speaker\":\"Bo\"", "\"text\":\" \"")).andExpect(status().isBadRequest());
        correct(owner, meeting, valid.replace("\"speaker\":\"Bo\"", "\"removed\":true")).andExpect(status().isBadRequest());
        correct(owner, meeting, valid.replace(line, "00000000-0000-0000-0000-000000000000")).andExpect(status().isBadRequest());
        correct(owner, meeting, "{\"baseVersion\":1,\"edits\":[]}").andExpect(status().isBadRequest());
        correct(editor, meeting, valid).andExpect(status().isOk());
    }

    @Test
    void recordingDoesNotReplaceAnExistingTranscriptUnlessAsked() throws Exception {
        TestUser owner = newUser();
        TestUser viewer = newUser();
        String meeting = newMeeting(owner, "Demo");
        share(owner, meeting, viewer.email(), "VIEWER");
        upload(owner, meeting, "a.txt", "Ana: Hi".getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, meeting, "COMPLETED");
        String file = JsonPath.read(upload(owner, meeting, "call.mp4", recording("a"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get(meeting + "/files").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$[0].job").isEmpty());

        transcribe(newUser(), file).andExpect(status().isNotFound());
        transcribe(viewer, file).andExpect(status().isForbidden());
        transcribe(owner, file).andExpect(status().isAccepted());
        awaitStatus(owner, meeting, "COMPLETED");
        transcript(owner, meeting).andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.sourceFileId").value(file))
                .andExpect(jsonPath("$.origin").value("SPEECH"));
    }

    @Test
    void recordingIsTranscribedInTheChosenLanguageAndAgainInAnother() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        mvc.perform(multipart(meeting + "/files").file(new MockMultipartFile("file", "call.mp4", null, recording("a")))
                .param("language", "xx").header("Authorization", owner.bearer())).andExpect(status().isBadRequest());
        String file = JsonPath.read(mvc.perform(multipart(meeting + "/files")
                .file(new MockMultipartFile("file", "call.mp4", null, recording("a")))
                .param("language", "hi").header("Authorization", owner.bearer())).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.language").value("hi")).andReturn().getResponse().getContentAsString(), "$.id");
        awaitStatus(owner, meeting, "COMPLETED");
        transcript(owner, meeting).andExpect(jsonPath("$.language").value("hi"));

        transcribe(owner, file, "xx").andExpect(status().isBadRequest());
        transcribe(owner, file, "ta").andExpect(status().isAccepted());
        await().untilAsserted(() -> transcript(owner, meeting).andExpect(jsonPath("$.versionNumber").value(2))
                .andExpect(jsonPath("$.language").value("ta")));
        awaitStatus(owner, meeting, "COMPLETED");
        // Without a language it is detected again.
        transcribe(owner, file).andExpect(status().isAccepted());
        await().untilAsserted(() -> transcript(owner, meeting).andExpect(jsonPath("$.versionNumber").value(3))
                .andExpect(jsonPath("$.language").value("en")));
        mvc.perform(get(meeting + "/transcript/versions").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void recordingIsNotTranscribedTwiceAtTheSameTime() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        String file = JsonPath.read(upload(owner, meeting, "call.mp4", recording("endless"))
                .andReturn().getResponse().getContentAsString(), "$.id");
        transcribe(owner, file).andExpect(status().isConflict());
        awaitStatus(owner, meeting, "RUNNING");
        transcribe(owner, file).andExpect(status().isConflict());
        mvc.perform(delete(meeting).header("Authorization", owner.bearer())).andExpect(status().isNoContent());
    }

    @Test
    void uploadedTranscriptStopsARunningTranscription() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "call.mp4", recording("endless"));
        await().untilAsserted(() -> mvc.perform(get(meeting + "/files").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$[0].job.progress").value(42)));

        // The import finishes although a slow job is running.
        upload(owner, meeting, "a.txt", "Ana: Hi".getBytes(StandardCharsets.UTF_8));
        awaitStatus(owner, meeting, "COMPLETED");
        await().untilAsserted(() -> assertThat(speech.endlessWorkStopped).isTrue());
        mvc.perform(get(meeting + "/files").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$[1].job.status").value("FAILED"))
                .andExpect(jsonPath("$[1].job.message").value(org.hamcrest.Matchers.startsWith("Stopped because")));
        transcript(owner, meeting).andExpect(jsonPath("$.origin").value("IMPORT"));
    }

    @Test
    void deletingTheMeetingStopsItsTranscription() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "call.mp4", recording("endless"));
        awaitStatus(owner, meeting, "RUNNING");
        mvc.perform(delete(meeting).header("Authorization", owner.bearer())).andExpect(status().isNoContent());
        await().untilAsserted(() -> assertThat(speech.endlessWorkStopped).isTrue());
    }

    @Test
    void waitsForTheSpeechServiceWithoutFailing() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        speech.offline = true;
        try {
            upload(owner, meeting, "call.mp4", recording("needs-service"));
            await().untilAsserted(() -> mvc.perform(get(meeting + "/files").header("Authorization", owner.bearer()))
                    .andExpect(jsonPath("$[0].job.message").value("Waiting for the speech service.")));
            Thread.sleep(1000); // enough for more than the three attempts of a real failure
        } finally {
            speech.offline = false;
        }
        awaitStatus(owner, meeting, "COMPLETED");
    }

    @Test
    void recordingWithoutSpeechIsExplained() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Demo");
        upload(owner, meeting, "call.mp4", recording("silence"));
        awaitStatus(owner, meeting, "FAILED");
        mvc.perform(get(meeting + "/files").header("Authorization", owner.bearer()))
                .andExpect(jsonPath("$[0].job.message").value("No speech was found in this recording."));
    }

    private ResultActions transcript(TestUser user, String meeting) throws Exception {
        return mvc.perform(get(meeting + "/transcript").header("Authorization", user.bearer())).andExpect(status().isOk());
    }

    private List<String> segmentIds(TestUser user, String meeting) throws Exception {
        return JsonPath.read(transcript(user, meeting).andReturn().getResponse().getContentAsString(), "$.segments[*].id");
    }

    private ResultActions correct(TestUser user, String meeting, String body) throws Exception {
        return mvc.perform(patch(meeting + "/transcript").header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions transcribe(TestUser user, String file) throws Exception {
        return mvc.perform(post("/api/v1/files/" + file + "/transcription").header("Authorization", user.bearer()));
    }

    private ResultActions transcribe(TestUser user, String file, String language) throws Exception {
        return mvc.perform(post("/api/v1/files/" + file + "/transcription").param("language", language)
                .header("Authorization", user.bearer()));
    }

    private static byte[] recording(String behaviour) {
        return ("\0\0\0\u0018ftypmp42-" + behaviour).getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String id(String meeting) {
        return meeting.substring(meeting.lastIndexOf('/') + 1);
    }
}
