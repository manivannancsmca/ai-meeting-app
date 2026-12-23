package com.nibe.meeting.meeting.dto;

import com.nibe.meeting.meeting.AccessLevel;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Give an email to link an account, or only a name for someone without one. */
public record ParticipantRequest(
        @Size(max = 100) String displayName,
        @Email @Size(max = 254) String email,
        @NotNull AccessLevel access) {
}
