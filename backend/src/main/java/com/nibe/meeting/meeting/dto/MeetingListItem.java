package com.nibe.meeting.meeting.dto;

import com.nibe.meeting.job.LatestJob;
import java.time.LocalDate;
import java.util.UUID;

/** @param job the newest job, or null when nothing was processed yet */
public record MeetingListItem(
        UUID id, String title, LocalDate meetingDate, String ownerName, LatestJob job) {
}
