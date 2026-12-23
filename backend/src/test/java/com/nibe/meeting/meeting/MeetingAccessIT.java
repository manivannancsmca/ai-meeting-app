package com.nibe.meeting.meeting;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nibe.meeting.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Every meeting endpoint as anonymous, stranger, listed participant, viewer, editor and owner. */
class MeetingAccessIT extends IntegrationTest {

    private static final String UPDATE = "{\"title\":\"Changed\",\"meetingDate\":\"2026-12-02\"}";
    private static final byte[] TEXT = "Ana: Hello".getBytes();

    @Test
    void strangersAndPeopleWithoutAccessSeeNothing() throws Exception {
        TestUser owner = newUser();
        TestUser stranger = newUser();
        TestUser listedOnly = newUser();
        String meeting = newMeeting(owner, "Secret plan");
        share(owner, meeting, listedOnly.email(), "NONE").andExpect(status().isCreated());

        for (TestUser user : new TestUser[] {stranger, listedOnly}) {
            expect(user, get(meeting), 404);
            expect(user, get(meeting + "/files"), 404);
            expect(user, get(meeting + "/transcript"), 404);
            expect(user, json(put(meeting), UPDATE), 404);
            expect(user, delete(meeting), 404);
            upload(user, meeting, "a.txt", TEXT).andExpect(status().isNotFound());
            share(user, meeting, user.email(), "EDITOR").andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/meetings").header("Authorization", user.bearer()))
                    .andExpect(jsonPath("$.items", hasSize(0)));
        }
        mvc.perform(get(meeting)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/meetings")).andExpect(status().isUnauthorized());
    }

    @Test
    void viewerReadsEditorChangesOnlyOwnerSharesAndDeletes() throws Exception {
        TestUser owner = newUser();
        TestUser viewer = newUser();
        TestUser editor = newUser();
        String meeting = newMeeting(owner, "Team call");
        share(owner, meeting, viewer.email(), "VIEWER").andExpect(status().isCreated());
        share(owner, meeting, editor.email().toUpperCase(), "EDITOR").andExpect(status().isCreated());

        expect(viewer, get(meeting), 200);
        expect(viewer, get(meeting + "/files"), 200);
        expect(viewer, get(meeting + "/transcript"), 204);
        expect(viewer, json(put(meeting), UPDATE), 403);
        upload(viewer, meeting, "a.txt", TEXT).andExpect(status().isForbidden());

        expect(editor, json(put(meeting), UPDATE), 200);
        upload(editor, meeting, "a.txt", TEXT).andExpect(status().isAccepted());
        expect(editor, delete(meeting), 403);
        share(editor, meeting, newUser().email(), "VIEWER").andExpect(status().isForbidden());

        expect(owner, delete(meeting), 204);
        expect(owner, get(meeting), 404);
    }

    @Test
    void withdrawnAccessTakesEffectAtOnce() throws Exception {
        TestUser owner = newUser();
        TestUser viewer = newUser();
        String meeting = newMeeting(owner, "Team call");
        String body = share(owner, meeting, viewer.email(), "VIEWER").andReturn().getResponse().getContentAsString();
        String participant = meeting + "/participants/" + JsonPath.read(body, "$.id");

        expect(viewer, get(meeting), 200);
        expect(owner, json(put(participant + "/access"), "{\"access\":\"NONE\"}"), 200);
        expect(viewer, get(meeting), 404);
        expect(owner, delete(participant), 204);

        // The participant id must belong to the meeting in the path.
        String other = newMeeting(owner, "Other");
        expect(owner, delete(other + "/participants/" + participant.substring(participant.lastIndexOf('/') + 1)), 404);
    }

    @Test
    void rejectsInvalidParticipants() throws Exception {
        TestUser owner = newUser();
        String meeting = newMeeting(owner, "Team call");
        share(owner, meeting, "nobody@example.com", "VIEWER").andExpect(status().isBadRequest());
        share(owner, meeting, newUser().email(), "OWNER").andExpect(status().isBadRequest());
        expect(owner, json(post(meeting + "/participants"), "{\"displayName\":\"Guest\",\"access\":\"EDITOR\"}"), 400);
        expect(owner, json(post(meeting + "/participants"), "{\"displayName\":\"Guest\",\"access\":\"NONE\"}"), 201);
        TestUser twice = newUser();
        share(owner, meeting, twice.email(), "VIEWER").andExpect(status().isCreated());
        share(owner, meeting, twice.email(), "VIEWER").andExpect(status().isConflict());
    }

    @Test
    void searchTreatsWildcardsAsText() throws Exception {
        TestUser owner = newUser();
        newMeeting(owner, "Budget 100% review");
        newMeeting(owner, "Sprint demo");
        for (String[] c : new String[][] {{"", "2"}, {"SPRINT", "1"}, {"%", "1"}, {"_", "0"}}) {
            mvc.perform(get("/api/v1/meetings").param("search", c[0]).header("Authorization", owner.bearer()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(Integer.parseInt(c[1])));
        }
        expect(owner, get("/api/v1/meetings?size=1000"), 400);
        expect(owner, json(post("/api/v1/meetings"), "{\"title\":\" \"}"), 400);
    }

    private void expect(TestUser user, MockHttpServletRequestBuilder request, int expected) throws Exception {
        mvc.perform(request.header("Authorization", user.bearer())).andExpect(status().is(expected));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
