package com.nibe.meeting.insight;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DecisionRequest(
        @NotBlank @Size(max = 300) String title,
        @Size(max = 5000) String description,
        @Size(max = 100) String owner,
        @NotNull DecisionCategory category,
        @NotNull DecisionType type) {
}
