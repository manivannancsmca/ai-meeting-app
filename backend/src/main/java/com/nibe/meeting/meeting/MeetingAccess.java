package com.nibe.meeting.meeting;

import com.nibe.meeting.common.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The single place that decides who may do what with a meeting. Every feature must go through it. */
@Component
public class MeetingAccess {

    private final MeetingRepository meetings;
    private final ParticipantRepository participants;

    public MeetingAccess(MeetingRepository meetings, ParticipantRepository participants) {
        this.meetings = meetings;
        this.participants = participants;
    }

    /** Returns the meeting, or fails with 404 when the user must not know it exists, or 403 when rights are missing. */
    @Transactional(readOnly = true)
    public Meeting require(UUID meetingId, UUID userId, AccessLevel required) {
        Meeting meeting = meetings.findById(meetingId).orElseThrow(MeetingAccess::notFound);
        AccessLevel actual = levelOf(meeting, userId);
        if (actual == AccessLevel.NONE) {
            throw notFound();
        }
        if (!actual.includes(required)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to do this.");
        }
        return meeting;
    }

    @Transactional(readOnly = true)
    public AccessLevel levelOf(Meeting meeting, UUID userId) {
        if (meeting.getOwner().getId().equals(userId)) {
            return AccessLevel.OWNER;
        }
        return participants.findByMeetingIdAndUserId(meeting.getId(), userId)
                .map(Participant::getAccess)
                .orElse(AccessLevel.NONE);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "This meeting was not found.");
    }
}
