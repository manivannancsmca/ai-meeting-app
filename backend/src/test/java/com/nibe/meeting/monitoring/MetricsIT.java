package com.nibe.meeting.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nibe.meeting.IntegrationTest;
import com.nibe.meeting.llm.FakeLlm;
import com.nibe.meeting.llm.LlmTask;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** The numbers for Prometheus exist, and tell nothing about people or the content of meetings. */
class MetricsIT extends IntegrationTest {

    @AfterEach
    void reset() {
        FakeLlm.reset();
    }

    @Test
    void measuresTheWholeWayOfAMeetingWithoutItsContent() throws Exception {
        FakeLlm.ANSWERS.put(LlmTask.ANSWER, "{\"found\":true,\"statements\":[{\"text\":\"Zelda paints the harbour.\",\"lines\":[1]}]}");
        TestUser user = newUser();
        String meeting = newMeeting(user, "Harbour project");
        upload(user, meeting, "secret-name.txt", "Zelda: I will paint the harbour.".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isAccepted());
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(200)).untilAsserted(() -> {
            assertThat(metrics()).containsPattern("background_job_seconds_count\\{[^}]*outcome=\"completed\"[^}]*type=\"search_index\"")
                    .containsPattern("rag_indexed_meetings [1-9]").containsPattern("meetings_stored [1-9]");
        });
        mvc.perform(post("/api/v1/assistant/questions").header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Who will paint the harbour?\"}"))
                .andExpect(status().isOk());

        assertThat(metrics()).containsPattern("files_uploaded_total\\{kind=\"transcript\"\\} [1-9]")
                .containsPattern("rag_questions_total\\{result=\"answered\"\\} [1-9]")
                .contains("rag_retrieval_seconds_bucket", "rag_similarity_bucket", "http_server_requests_seconds_bucket",
                        "background_jobs_current{status=\"failed\"", "background_jobs_oldest_waiting_seconds{",
                        "dependency_up{name=\"speech\"} 0", "llm_retries_total", "llm_fallbacks_total", "llm_circuit_open")
                .doesNotContainIgnoringCase("harbour").doesNotContainIgnoringCase("zelda").doesNotContain("secret-name")
                .doesNotContain("@example.com").doesNotContainPattern("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}");
    }

    private String metrics() throws Exception {
        return mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}
