package com.nibe.meeting.insight;

import com.nibe.meeting.transcript.TranscriptSegment;
import java.util.UUID;

/**
 * The transcript line that proves a statement.
 *
 * @param fileId the file this transcript came from. The time only fits this recording.
 */
public record Source(UUID fileId, Long startMs, String speaker, String text) {

    static Source from(TranscriptSegment segment) {
        return segment == null ? null : new Source(segment.getVersion().getSourceFileId(), segment.getStartMs(),
                segment.getSpeaker() == null ? null : segment.getSpeaker().getLabel(), segment.getText());
    }
}
