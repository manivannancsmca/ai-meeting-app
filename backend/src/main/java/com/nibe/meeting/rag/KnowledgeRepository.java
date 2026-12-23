package com.nibe.meeting.rag;

import com.nibe.meeting.rag.SearchIndex.Hit;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads what the assistant may use. {@link #findMeetings} applies the access rules; every other query only accepts
 * meetings or versions from its result.
 */
@Repository
class KnowledgeRepository {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final int MAX_MEETINGS = 5000;

    /**
     * @param versionId the current transcript, or null
     * @param indexed   false while the transcript cannot be searched yet
     */
    record ScopeMeeting(UUID id, String title, LocalDate date, UUID versionId, boolean indexed) {

        /** With the name of the month: in "2026-12-21", the 12 would seem to prove a wrong "12 January". */
        String dateText() {
            return DATE.format(date);
        }
    }

    private final JdbcClient jdbc;

    KnowledgeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The meetings that the user may read, newest first. The rules are the same as in MeetingAccess.
     * Archived meetings are only searched when the user asks about that one meeting. */
    List<ScopeMeeting> findMeetings(UUID userId, UUID meetingId, QuestionPlan plan, String embeddingModel) {
        return jdbc.sql("""
                select m.id, m.title, m.meeting_date as date, v.id as version_id,
                       exists (select 1 from transcript_chunks c
                               where c.version_id = v.id and c.embedding_model = :model) as indexed
                from meetings m
                left join lateral (select id from transcript_versions
                                   where meeting_id = m.id order by version_number desc limit 1) v on true
                where (m.owner_id = :user or exists (
                        select 1 from meeting_participants p
                        where p.meeting_id = m.id and p.user_id = :user and p.access <> 'NONE'))
                  and (cast(:meeting as uuid) is null or m.id = :meeting)
                  and (cast(:meeting as uuid) is not null or m.archived_at is null)
                  and (cast(:from as date) is null or m.meeting_date >= :from)
                  and (cast(:to as date) is null or m.meeting_date <= :to)
                order by m.meeting_date desc, m.created_at desc
                limit :limit
                """).param("model", embeddingModel).param("user", userId).param("meeting", meetingId)
                .param("from", plan.from()).param("to", plan.to())
                .param("limit", plan.newest() == null ? MAX_MEETINGS : plan.newest())
                .query(ScopeMeeting.class).list();
    }

    List<ContextLine> findTranscript(Hit hit) {
        return jdbc.sql("""
                select v.meeting_id, coalesce(p.label || ': ', '') || s.text as prompt, s.position, s.id as segment_id,
                       v.source_file_id as file_id, s.start_ms, p.label as speaker, s.text
                from transcript_segments s join transcript_versions v on v.id = s.version_id
                left join meeting_speakers p on p.id = s.speaker_id
                where s.version_id = ? and s.position between ? and ? order by s.position
                """).params(hit.versionId(), hit.firstLine(), hit.lastLine()).query(ContextLine.class).list();
    }

    /** Tasks that share words with the question come first. After that, all meetings get their turn, newest first. */
    List<ContextLine> findTasks(Collection<UUID> meetingIds, String question, QuestionPlan plan, UUID userId, String userName, int limit) {
        return findNotes("""
                select 'Task: ' || i.title || case when :brief then '' else coalesce('. ' || rtrim(i.description, '.'), '') end
                       || '. Assigned to: ' || coalesce(i.assignee, 'nobody') || case when i.needs_confirmation then ' (not certain)' else '' end
                       || '. Deadline: ' || coalesce(to_char(i.due_date, 'FMDD FMMonth YYYY'), i.due_text, 'none')
                       || '. Status: ' || lower(replace(i.status, '_', ' ')) as prompt,
                       i.meeting_id, i.segment_id, i.title, i.created_at,
                       concat_ws(' ', i.title, i.description, i.assignee) as words
                from meeting_action_items i
                where not i.removed and (not :openOnly or i.status not in ('COMPLETED', 'CANCELLED'))
                  and (not :mine or lower(i.assignee) = lower(:userName) or starts_with(lower(:userName), lower(i.assignee) || ' ')
                       or i.participant_id in (select id from meeting_participants where user_id = :user))
                """, meetingIds, question, limit,
                Map.of("brief", plan.taskList(), "openOnly", plan.openTasksOnly(), "mine", plan.myTasks(), "userName", userName, "user", userId));
    }

    boolean hasTasks(Collection<UUID> meetingIds) {
        return jdbc.sql("select exists (select 1 from meeting_action_items where not removed and meeting_id in (:meetings))")
                .param("meetings", meetingIds).query(Boolean.class).single();
    }

    List<ContextLine> findDecisions(Collection<UUID> meetingIds, String question, int limit) {
        return findNotes("""
                select case i.type when 'CONFIRMED' then 'Decision: ' when 'REJECTED' then 'Refused proposal: '
                                   when 'OPEN' then 'Not decided yet: ' else 'Proposal, may not be decided: ' end
                       || i.title || coalesce('. ' || i.description, '') as prompt,
                       i.meeting_id, i.segment_id, i.title, i.created_at,
                       concat_ws(' ', i.title, i.description, i.owner) as words
                from meeting_decisions i where not i.removed
                """, meetingIds, question, limit, Map.of());
    }

    List<ContextLine> findPoints(Collection<UUID> meetingIds, String question, int limit) {
        return findNotes("""
                select case i.kind when 'QUESTION' then 'Open question: ' when 'RISK' then 'Risk: '
                                   when 'NEXT_STEP' then 'Next step: ' else 'Discussed: ' end || i.text as prompt,
                       u.meeting_id, i.segment_id, i.text as title, i.created_at, i.text as words
                from summary_points i join meeting_summaries u on u.id = i.summary_id
                where i.kind <> 'TOPIC' and u.version_number =
                      (select max(version_number) from meeting_summaries where meeting_id = u.meeting_id)
                """, meetingIds, question, limit, Map.of());
    }

    private List<ContextLine> findNotes(String notes, Collection<UUID> meetingIds, String question, int limit,
            Map<String, ?> more) {
        return jdbc.sql("""
                select n.meeting_id, n.prompt, null::int as position, n.segment_id, v.source_file_id as file_id, s.start_ms, p.label as speaker,
                       coalesce(s.text, n.title) as text
                from (%s) n
                join meetings m on m.id = n.meeting_id
                left join transcript_segments s on s.id = n.segment_id
                left join transcript_versions v on v.id = s.version_id
                left join meeting_speakers p on p.id = s.speaker_id
                where n.meeting_id in (:meetings)
                order by ts_rank(to_tsvector('english', n.words), %s) desc,
                         row_number() over (partition by n.meeting_id order by n.created_at), m.meeting_date desc
                limit :limit
                """.formatted(notes, SearchIndex.ANY_WORD)).param("meetings", meetingIds).param("question", question)
                .param("limit", limit).params(more).query(ContextLine.class).list();
    }

    /** Everybody who is known in these meetings. */
    List<String> findNames(Collection<UUID> meetingIds) {
        return jdbc.sql("""
                select label from meeting_speakers where meeting_id in (:meetings)
                union select display_name from meeting_participants where meeting_id in (:meetings)
                union select u.display_name from meetings m join users u on u.id = m.owner_id where m.id in (:meetings)
                union select assignee from meeting_action_items where meeting_id in (:meetings) and assignee is not null
                union select owner from meeting_decisions where meeting_id in (:meetings) and owner is not null
                """).param("meetings", meetingIds).query(String.class).list();
    }

    /** True when nothing is going on that would make this meeting searchable. */
    boolean needsIndexJob(UUID meetingId) {
        return jdbc.sql("""
                select coalesce((select status = 'FAILED' from processing_jobs where meeting_id = ? and type = 'SEARCH_INDEX'
                                 order by created_at desc limit 1), true)
                """).params(meetingId).query(Boolean.class).single();
    }
}
