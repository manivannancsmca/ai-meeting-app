package com.nibe.meeting.meeting.dto;

import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.Participant;
import java.util.UUID;

public record ParticipantResponse(UUID id, String displayName, String email, AccessLevel access) {

    public static ParticipantResponse from(Participant p) {
        return new ParticipantResponse(
                p.getId(), p.getDisplayName(), p.getUser() == null ? null : p.getUser().getEmail(), p.getAccess());
    }
}
