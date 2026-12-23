package com.nibe.meeting.transcript;

import java.time.Instant;

/**
 * One line of the version history.
 *
 * @param restoredVersion only for RESTORE
 * @param createdBy       who corrected or restored it, otherwise null
 * @param fileName        the file the text originally came from, or null when it was deleted
 */
public record TranscriptVersionInfo(
        int versionNumber, TranscriptOrigin origin, Integer restoredVersion, String createdBy, String fileName,
        Instant createdAt) {
}
