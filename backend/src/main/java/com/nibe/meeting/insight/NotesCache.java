package com.nibe.meeting.insight;

import com.nibe.meeting.llm.LlmAnswer;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Remembers what the model answered for each part of a transcript. After a correction, only the changed parts are sent
 * again, and a job that was interrupted goes on where it stopped.
 */
@Repository
class NotesCache {

    record Entry(String answer, String model) {
    }

    private final JdbcClient jdbc;
    private final JsonMapper json;

    NotesCache(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    <T> Optional<LlmAnswer<T>> find(UUID meetingId, String requestHash, Class<T> type) {
        return jdbc.sql("select answer, model from meeting_notes_cache where meeting_id = ? and request_hash = ?")
                .params(meetingId, requestHash).query(Entry.class).optional()
                .map(entry -> new LlmAnswer<>(json.readValue(entry.answer(), type), entry.model()));
    }

    /** Stores nothing when the meeting was deleted meanwhile. */
    void add(UUID meetingId, String requestHash, LlmAnswer<?> answer) {
        jdbc.sql("""
                insert into meeting_notes_cache (meeting_id, request_hash, answer, model, created_at)
                select id, ?, ?, ?, now() from meetings where id = ?
                on conflict do nothing
                """).params(requestHash, json.writeValueAsString(answer.value()), answer.model(), meetingId).update();
    }

    /** Removes the answers for text that is not in the transcript any more. */
    void keepOnly(UUID meetingId, Collection<String> requestHashes) {
        jdbc.sql("delete from meeting_notes_cache where meeting_id = :meeting and request_hash not in (:hashes)")
                .param("meeting", meetingId).param("hashes", requestHashes).update();
    }

    void clear(UUID meetingId) {
        jdbc.sql("delete from meeting_notes_cache where meeting_id = ?").params(meetingId).update();
    }
}
