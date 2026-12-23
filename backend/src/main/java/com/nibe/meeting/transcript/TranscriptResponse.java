package com.nibe.meeting.transcript;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param sourceFileId the recording or transcript file that the text came from, or null
 * @param language     language code chosen by a user or detected by the speech model, or null
 */
public record TranscriptResponse(
        int versionNumber, TranscriptOrigin origin, Integer restoredVersion, UUID sourceFileId, String language, Instant createdAt,
        List<Segment> segments) {

    public record Segment(UUID id, String speaker, Long startMs, Long endMs, String text, Float confidence) {
    }

    static TranscriptResponse from(TranscriptVersion version, List<TranscriptSegment> segments) {
        return new TranscriptResponse(version.getVersionNumber(), version.getOrigin(), version.getRestoredVersion(),
                version.getSourceFileId(), version.getLanguage(), version.getCreatedAt(), segments.stream().map(TranscriptResponse::toSegment).toList());
    }

    private static Segment toSegment(TranscriptSegment s) {
        return new Segment(s.getId(), s.getSpeaker() == null ? null : s.getSpeaker().getLabel(),
                s.getStartMs(), s.getEndMs(), s.getText(), s.getConfidence());
    }
}
