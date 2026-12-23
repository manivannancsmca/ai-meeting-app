package com.nibe.meeting.rag;

import com.nibe.meeting.rag.TranscriptChunker.Chunk;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Stores and searches transcript chunks. Callers decide which transcript versions a user may search. */
@Repository
class SearchIndex {

    /** @param similarity from -1 to 1; 1 means the same */
    record Hit(UUID versionId, int firstLine, int lastLine, double similarity) {
    }

    private final JdbcClient jdbc;

    SearchIndex(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @param textHash fingerprint of the text that was turned into the vector
     *  @param vector   in the text form of PostgreSQL */
    record Vector(String textHash, String vector) {
    }

    /** The vectors of a meeting that can be used again for the same text. */
    Map<String, String> findVectors(UUID meetingId, String model) {
        Map<String, String> result = new HashMap<>();
        jdbc.sql("""
                select c.text_hash, c.embedding::text as vector
                from transcript_chunks c join transcript_versions v on v.id = c.version_id
                where v.meeting_id = ? and c.embedding_model = ? and c.text_hash is not null
                """).params(meetingId, model).query(Vector.class).list().forEach(v -> result.put(v.textHash(), v.vector()));
        return result;
    }

    /** Replaces the chunks of this and all older versions. A newer version is never touched. */
    void replace(UUID versionId, String title, String model, List<Chunk> chunks, List<Vector> vectors) {
        jdbc.sql("""
                delete from transcript_chunks where version_id in (
                    select old.id from transcript_versions v join transcript_versions old
                      on old.meeting_id = v.meeting_id and old.version_number <= v.version_number
                    where v.id = ?)
                """).params(versionId).update();
        for (int i = 0; i < chunks.size(); i++) {
            Chunk chunk = chunks.get(i);
            jdbc.sql("""
                    insert into transcript_chunks (id, version_id, position, first_line, last_line, embedding_model, text_hash, embedding, words, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?::vector, to_tsvector('english', ?), now())
                    """).params(UUID.randomUUID(), versionId, i, chunk.firstLine(), chunk.lastLine(), model,
                    vectors.get(i).textHash(), vectors.get(i).vector(), title + "\n" + chunk.text()).update();
        }
    }

    List<Hit> findByMeaning(Collection<UUID> versionIds, String model, float[] question, int limit) {
        return jdbc.sql("""
                select version_id, first_line, last_line, 1 - (embedding <=> :question::vector) as similarity
                from transcript_chunks where version_id in (:versions) and embedding_model = :model
                order by embedding <=> :question::vector limit :limit
                """).param("question", Arrays.toString(question)).param("versions", versionIds)
                .param("model", model).param("limit", limit).query(Hit.class).list();
    }

    /** Finds names, numbers and product names, which the search by meaning may miss. One common word is enough. */
    List<Hit> findByWords(Collection<UUID> versionIds, String question, int limit) {
        return jdbc.sql("""
                select version_id, first_line, last_line, 0.0::float8 as similarity
                from transcript_chunks, (select %s as query) q
                where version_id in (:versions) and words @@ query
                order by ts_rank(words, query) desc, version_id, position limit :limit
                """.formatted(ANY_WORD)).param("question", question).param("versions", versionIds)
                .param("limit", limit).query(Hit.class).list();
    }

    /** A text query that matches any word of :question. PostgreSQL's own function would demand all of them. */
    static final String ANY_WORD = "replace(plainto_tsquery('english', :question)::text, '&', '|')::tsquery";
}
