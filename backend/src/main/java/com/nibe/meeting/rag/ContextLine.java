package com.nibe.meeting.rag;

import java.util.UUID;

/**
 * One numbered line that the model sees, together with its place in the transcript.
 *
 * @param prompt    what the model reads
 * @param position  place in the transcript, or null for notes
 * @param segmentId null for tasks and decisions that a person added without a transcript line
 * @param text      the transcript line, or the task or decision if there is none
 */
record ContextLine(UUID meetingId, String prompt, Integer position, UUID segmentId, UUID fileId, Long startMs,
        String speaker, String text) {
}
