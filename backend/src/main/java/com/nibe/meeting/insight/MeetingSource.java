package com.nibe.meeting.insight;

import com.nibe.meeting.transcript.TranscriptSegment;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Everything the generation needs to know about a meeting. */
record MeetingSource(UUID meetingId, UUID transcriptVersionId, String title, LocalDate meetingDate, List<Person> people,
        List<TranscriptSegment> segments) {

    /** @param participantId null for the owner and for names that only appear as speakers */
    record Person(String name, UUID participantId) {
    }
}
