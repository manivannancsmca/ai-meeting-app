package com.nibe.meeting.insight;

import java.time.Instant;
import java.util.List;

/** @param transcriptVersion the transcript version that this summary describes */
public record SummaryResponse(
        int versionNumber, int transcriptVersion, String model, Instant createdAt, String objective, String overview,
        List<Point> points) {

    public record Point(PointKind kind, String text, Source source) {
    }

    static SummaryResponse from(Summary s) {
        return new SummaryResponse(s.getVersionNumber(), s.getTranscriptVersion().getVersionNumber(), s.getLlmModel(),
                s.getCreatedAt(), s.getObjective(), s.getOverview(), s.getPoints().stream()
                        .map(p -> new Point(p.getKind(), p.getText(), Source.from(p.getSegment()))).toList());
    }
}
