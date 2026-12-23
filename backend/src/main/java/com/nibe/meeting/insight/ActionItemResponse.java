package com.nibe.meeting.insight;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * @param participantId the participant with the name of the assignee, or null
 * @param dueText       the deadline in the words of the meeting, or null
 * @param source        the transcript line behind an AI item, or null
 */
public record ActionItemResponse(
        UUID id, String title, String description, String assignee, UUID participantId, boolean needsConfirmation,
        LocalDate dueDate, String dueText, Priority priority, ActionStatus status, Source source,
        Instant createdAt, Instant updatedAt) {

    static ActionItemResponse from(ActionItem item) {
        return new ActionItemResponse(item.getId(), item.getTitle(), item.getDescription(), item.getAssignee(),
                item.getParticipantId(), item.isNeedsConfirmation(), item.getDueDate(), item.getDueText(),
                item.getPriority(), item.getStatus(), Source.from(item.getSegment()), item.getCreatedAt(), item.getUpdatedAt());
    }
}
