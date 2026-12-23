package com.nibe.meeting.rag;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param statements    sentences of the answer, each with at least one source. Empty when nothing was found.
 * @param message       why there is no answer, or null
 * @param searched      which meetings were used, in words
 * @param notSearchable number of meetings that are not prepared for the search yet
 */
public record AssistantAnswer(List<Statement> statements, String message, String searched, int notSearchable) {

    public record Statement(String text, List<Source> sources) {
    }

    /** @param segmentId the transcript line, or null for a task or decision that a person added */
    public record Source(UUID meetingId, String meetingTitle, LocalDate meetingDate, UUID segmentId, UUID fileId,
            Long startMs, String speaker, String text) {
    }
}
