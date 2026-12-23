package com.nibe.meeting.insight;

import java.time.Instant;

/** One line of the version history. The summary itself is loaded separately. */
public record SummaryInfo(int versionNumber, int transcriptVersion, String model, Instant createdAt) {
}
