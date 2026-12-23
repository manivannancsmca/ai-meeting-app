package com.nibe.meeting.meeting;

/** From least to most rights. The order matters. */
public enum AccessLevel {
    NONE,
    VIEWER,
    EDITOR,
    OWNER;

    public boolean includes(AccessLevel required) {
        return compareTo(required) >= 0;
    }
}
