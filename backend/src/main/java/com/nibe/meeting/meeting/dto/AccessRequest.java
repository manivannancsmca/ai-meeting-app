package com.nibe.meeting.meeting.dto;

import com.nibe.meeting.meeting.AccessLevel;
import jakarta.validation.constraints.NotNull;

public record AccessRequest(@NotNull AccessLevel access) {
}
