package com.nibe.meeting.insight;

import java.time.Instant;
import java.util.UUID;

/** @param source the transcript line behind an AI item, or null */
public record DecisionResponse(
        UUID id, String title, String description, String owner, DecisionCategory category, DecisionType type,
        Source source, Instant createdAt, Instant updatedAt) {

    static DecisionResponse from(Decision decision) {
        return new DecisionResponse(decision.getId(), decision.getTitle(), decision.getDescription(), decision.getOwner(),
                decision.getCategory(), decision.getType(), Source.from(decision.getSegment()),
                decision.getCreatedAt(), decision.getUpdatedAt());
    }
}
