package com.nibe.meeting.user;

import java.util.List;
import java.util.UUID;

public record UserResponse(UUID id, String email, String displayName, List<String> roles) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.roleNames());
    }
}
