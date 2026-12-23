package com.nibe.meeting.insight;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * @param assignee          any name. It is linked to the participant with this name, if there is one.
 * @param assigneeConfirmed true when the user has checked an uncertain assignment; may be missing
 */
public record ActionItemRequest(
        @NotBlank @Size(max = 300) String title,
        @Size(max = 5000) String description,
        @Size(max = 100) String assignee,
        LocalDate dueDate,
        @NotNull Priority priority,
        @NotNull ActionStatus status,
        Boolean assigneeConfirmed) {
}
