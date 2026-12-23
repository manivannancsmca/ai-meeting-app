package com.nibe.meeting.insight;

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
import com.nibe.meeting.llm.LlmTask;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** From a transcript to summary, action items and decisions, and what happens to them later. */
class MeetingNotesIT extends IntegrationTest {

    private static final String TRANSCRIPT = """
            [00:05] Ana: We release on Friday. Everybody fine with that?
            [00:10] Ravi: Agreed. I will ask Maria by tomorrow.
            [00:20] Lena: Maybe we could buy a new tool.
            """;
    private static final String EDIT = """
            {"title":"%s","description":"","assignee":"%s","dueDate":"2026-12-24","priority":"HIGH","status":"IN_PROGRESS"%s}""";

    @Autowired
    JdbcTemplate jdbc;

    private TestUser owner;
    private String meeting;

    @BeforeEach
    void prepareAnswers() throws Exception {
        FakeLlm.ANSWERS.put(LlmTask.MEETING_NOTES, """
                {"topics":[{"line":1,"text":"Release"},{"line":99,"text":"Invented"}],"points":[],"questions":[],
                 "risks":[{"line":3,"text":"none"}],"nextSteps":[{"line":3,"text":"Bye."}]}""");
        FakeLlm.ANSWERS.put(LlmTask.ACTION_ITEMS, """
                {"actionItems":[
                 {"line":2,"title":"Ask Maria","description":"","assignee":"Ravi","due":"by tomorrow","priority":"MEDIUM"},
                 {"line":3,"title":"Buy a tool","description":"","assignee":"Lena","due":"by Monday","priority":"LOW"}]}""");
        FakeLlm.ANSWERS.put(LlmTask.DECISIONS, """
                {"decisions":[
                 {"line":1,"title":"Release on Friday","description":"","type":"CONFIRMED","owner":"Ana","category":"PLANNING"},
                 {"line":2,"title":"Ask Maria","description":"","type":"PROPOSED","owner":"","category":"OTHER"},
                 {"line":3,"title":"Buy a new tool","description":"","type":"CONFIRMED","owner":"Lena","category":"BUDGET"}]}""");
        FakeLlm.ANSWERS.put(LlmTask.OVERVIEW, "{\"objective\":\"Plan the release\",\"overview\":\"The release is on Friday.\"}");
        owner = newUser();
        meeting = newMeeting(owner, "Demo");
    }

    @AfterEach
    void reset() {
        FakeLlm.reset();
    }

    @Test
    void writesCheckedNotesAfterATranscriptIsUploaded() throws Exception {
        upload(owner, meeting, "a.txt", bytes(TRANSCRIPT));
        awaitSummary(1);
        read("/summaries/current").andExpect(jsonPath("$.outdated").value(false))
                .andExpect(jsonPath("$.summary.objective").value("Plan the release"))
                .andExpect(jsonPath("$.summary.model").value("fake-llm"))
                .andExpect(jsonPath("$.summary.points.length()").value(1))
                .andExpect(jsonPath("$.summary.points[0].source.startMs").value(5000));
        assertThat(FakeLlm.REQUESTS.get(LlmTask.OVERVIEW)).contains("Title: Demo", "Topic: Release", "Decided: Release on Friday").doesNotContain("Invented");

        read("/action-items").andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].assignee").value("Ravi"))
                .andExpect(jsonPath("$[0].needsConfirmation").value(false))
                .andExpect(jsonPath("$[0].dueDate").value("2026-12-02")) // the meeting is on 2026-12-01
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1].needsConfirmation").value(true))
                .andExpect(jsonPath("$[1].dueDate").isEmpty())
                .andExpect(jsonPath("$[1].dueText").isEmpty());
        read("/decisions").andExpect(jsonPath("$[0].type").value("CONFIRMED"))
                .andExpect(jsonPath("$[1].type").value("PROPOSED"))
                .andExpect(jsonPath("$.length()").value(2)); // the task is not repeated as a proposal
        assertThat(jdbc.queryForObject("select count(*) from llm_usage_logs where meeting_id = ?::uuid and cost_usd > 0",
                Integer.class, id(meeting))).isEqualTo(4);
    }

    @Test
    void newNotesKeepWhatPeopleChanged() throws Exception {
        upload(owner, meeting, "a.txt", bytes(TRANSCRIPT));
        awaitSummary(1);
        List<String> ids = ids("/action-items");
        send(put(meeting + "/action-items/" + ids.get(0)), owner, EDIT.formatted("Call Maria", "Lena", "")).andExpect(status().isOk());
        send(delete(meeting + "/action-items/" + ids.get(1)), owner, null).andExpect(status().isNoContent());
        send(post(meeting + "/action-items"), owner, EDIT.formatted("Order cake", "", "")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").isEmpty());
        String decision = ids("/decisions").get(1);
        send(put(meeting + "/decisions/" + decision), owner, """
                {"title":"No new tool","description":"","owner":"","category":"BUDGET","type":"REJECTED"}""").andExpect(status().isOk());

        // The transcript is corrected: the summary is outdated, but is only written again when asked.
        String line = JsonPath.read(body(read("/transcript")), "$.segments[0].id");
        send(patch(meeting + "/transcript"), owner, """
                {"baseVersion":1,"edits":[{"segmentId":"%s","speaker":"Anna"}]}""".formatted(line)).andExpect(status().isOk());
        read("/summaries/current").andExpect(jsonPath("$.outdated").value(true));
        send(post(meeting + "/summaries"), owner, null).andExpect(status().isAccepted());
        awaitSummary(2);

        read("/summaries/current").andExpect(jsonPath("$.outdated").value(false))
                .andExpect(jsonPath("$.summary.transcriptVersion").value(2));
        read("/summaries/1").andExpect(jsonPath("$.transcriptVersion").value(1));
        assertThat(this.<String>values("/action-items", "title")).containsExactlyInAnyOrder("Call Maria", "Order cake");
        assertThat(this.<String>values("/decisions", "title")).containsExactlyInAnyOrder("Release on Friday", "No new tool");
    }

    @Test
    void changingTheStatusDoesNotConfirmTheAssigneeAndIsRecorded() throws Exception {
        upload(owner, meeting, "a.txt", bytes(TRANSCRIPT));
        awaitSummary(1);
        String item = meeting + "/action-items/" + ids("/action-items").get(1);
        send(put(item), owner, EDIT.formatted("Buy a tool", "Lena", "")).andExpect(jsonPath("$.needsConfirmation").value(true));
        send(put(item), owner, EDIT.formatted("Buy a tool", "Lena", ",\"assigneeConfirmed\":true"))
                .andExpect(jsonPath("$.needsConfirmation").value(false));
        String history = body(mvc.perform(get(item + "/history").header("Authorization", owner.bearer())));
        assertThat(JsonPath.<List<String>>read(history, "$[*].field")).containsExactlyInAnyOrder("dueDate", "priority", "status");
        assertThat(JsonPath.<List<String>>read(history, "$[?(@.field=='status')].oldValue")).containsExactly("PENDING");
    }

    @Test
    void accessRulesApply() throws Exception {
        TestUser viewer = newUser();
        TestUser stranger = newUser();
        share(owner, meeting, viewer.email(), "VIEWER");
        send(post(meeting + "/summaries"), owner, null).andExpect(status().isConflict()); // no transcript yet
        upload(owner, meeting, "a.txt", bytes(TRANSCRIPT));
        awaitSummary(1);
        String item = ids("/action-items").getFirst();
        String decision = ids("/decisions").getFirst();
        String decisionBody = "{\"title\":\"x\",\"category\":\"OTHER\",\"type\":\"OPEN\"}";
        String itemBody = EDIT.formatted("x", "", "");

        for (String path : List.of("/summaries/current", "/summaries/1", "/action-items", "/decisions", "/action-items/" + item + "/history")) {
            mvc.perform(get(meeting + path)).andExpect(status().isUnauthorized());
            send(get(meeting + path), stranger, null).andExpect(status().isNotFound());
            send(get(meeting + path), viewer, null).andExpect(status().isOk());
        }
        for (var user : List.of(viewer, stranger)) {
            int expected = user == viewer ? 403 : 404;
            send(post(meeting + "/summaries"), user, null).andExpect(status().is(expected));
            send(post(meeting + "/action-items"), user, itemBody).andExpect(status().is(expected));
            send(put(meeting + "/action-items/" + item), user, itemBody).andExpect(status().is(expected));
            send(delete(meeting + "/action-items/" + item), user, null).andExpect(status().is(expected));
            send(post(meeting + "/decisions"), user, decisionBody).andExpect(status().is(expected));
            send(put(meeting + "/decisions/" + decision), user, decisionBody).andExpect(status().is(expected));
            send(delete(meeting + "/decisions/" + decision), user, null).andExpect(status().is(expected));
        }
        // An item cannot be reached through another meeting of the attacker.
        String other = newMeeting(stranger, "Other");
        send(put(other + "/action-items/" + item), stranger, itemBody).andExpect(status().isNotFound());
        send(get(other + "/action-items/" + item + "/history"), stranger, null).andExpect(status().isNotFound());
        send(put(other + "/decisions/" + decision), stranger, decisionBody).andExpect(status().isNotFound());
    }

    @Test
    void waitsWhileTheModelServiceIsOff() throws Exception {
        FakeLlm.offline = true;
        upload(owner, meeting, "a.txt", bytes(TRANSCRIPT));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> read("/summaries/current")
                .andExpect(jsonPath("$.job.message").value(org.hamcrest.Matchers.startsWith("Waiting for the AI model"))));
        assertThat(jdbc.queryForObject("select status from processing_jobs where type = 'MEETING_NOTES' and meeting_id = ?::uuid",
                String.class, id(meeting))).isIn("QUEUED", "RUNNING");
    }

    @Test
    void deletingTheMeetingRemovesEverythingButKeepsUsage() throws Exception {
        upload(owner, meeting, "a.txt", bytes(TRANSCRIPT));
        awaitSummary(1);
        int usage = jdbc.queryForObject("select count(*) from llm_usage_logs", Integer.class);
        send(delete(meeting), owner, null).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from meeting_action_items where meeting_id = ?::uuid", Integer.class, id(meeting))).isZero();
        assertThat(jdbc.queryForObject("select count(*) from llm_usage_logs", Integer.class)).isEqualTo(usage);
    }

    private void awaitSummary(int version) {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                read("/summaries/current").andExpect(jsonPath("$.summary.versionNumber").value(version)));
    }

    private ResultActions read(String path) throws Exception {
        return send(get(meeting + path), owner, null).andExpect(status().isOk());
    }

    private List<String> ids(String path) throws Exception {
        return values(path, "id");
    }

    private <T> List<T> values(String path, String field) throws Exception {
        return JsonPath.read(body(read(path)), "$[*]." + field);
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

    private static String id(String meeting) {
        return meeting.substring(meeting.lastIndexOf('/') + 1);
    }
}
