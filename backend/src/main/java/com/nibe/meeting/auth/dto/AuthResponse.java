package com.nibe.meeting.auth.dto;

import com.nibe.meeting.user.UserResponse;

public record AuthResponse(String accessToken, long expiresInSeconds, UserResponse user) {
}
