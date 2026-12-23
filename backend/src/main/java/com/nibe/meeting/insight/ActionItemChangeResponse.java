package com.nibe.meeting.insight;

import java.time.Instant;

/** @param changedBy null when the account no longer exists */
public record ActionItemChangeResponse(String changedBy, String field, String oldValue, String newValue, Instant changedAt) {

    static ActionItemChangeResponse from(ActionItemChange c) {
        return new ActionItemChangeResponse(c.getChangedBy() == null ? null : c.getChangedBy().getDisplayName(),
                c.getField(), c.getOldValue(), c.getNewValue(), c.getCreatedAt());
    }
}
