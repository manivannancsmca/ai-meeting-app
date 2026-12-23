package com.nibe.meeting.meeting.dto;

import com.nibe.meeting.meeting.AccessLevel;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** @param access what the current user may do */
public record MeetingResponse(
        UUID id, String title, String description, LocalDate meetingDate, boolean archived, String ownerName,
        AccessLevel access, List<ParticipantResponse> participants) {
}
