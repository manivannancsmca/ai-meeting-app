package com.nibe.meeting.transcript;

import com.nibe.meeting.transcript.TranscriptDiff.Change;
import java.util.List;

/** The text of one version, with the differences from the version before it. */
public record TranscriptChanges(int versionNumber, List<Line> lines) {

    /**
     * @param change     ADDED, REMOVED, SPEAKER (same text, other speaker), or null when nothing changed
     * @param oldSpeaker only for SPEAKER; null means unknown
     */
    public record Line(String speaker, Long startMs, String text, Change change, String oldSpeaker) {
    }

    static TranscriptChanges from(int versionNumber, List<TranscriptDiff.Line> lines) {
        return new TranscriptChanges(versionNumber, lines.stream().map(line -> new Line(line.segment().speaker(),
                line.segment().startMs(), line.segment().text(), line.change(), line.oldSpeaker())).toList());
    }
}
