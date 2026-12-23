package com.nibe.meeting.insight;

import com.nibe.meeting.insight.MeetingNotes.Action;
import com.nibe.meeting.insight.MeetingNotes.Assignment;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "meeting_action_items")
public class ActionItem extends MeetingItem {

    private String assignee;
    private UUID participantId;
    private boolean needsConfirmation;
    private LocalDate dueDate;

    /** The words in the transcript that state the deadline, also when no exact date can be derived. */
    private String dueText;

    @Enumerated(EnumType.STRING)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    private ActionStatus status = ActionStatus.PENDING;

    protected ActionItem() {
    }

    ActionItem(UUID meetingId, Action found) {
        super(meetingId, found.segment(), found.title(), found.description());
        assign(found.assignment());
        this.dueDate = found.dueDate();
        this.dueText = found.dueText();
        this.priority = found.priority();
    }

    ActionItem(UUID meetingId, ActionItemRequest request, Assignment assignment) {
        super(meetingId, null, request.title().strip(), null);
        edit(request, assignment);
    }

    void edit(ActionItemRequest request, Assignment assignment) {
        edit(request.title().strip(), request.description() == null || request.description().isBlank()
                ? null : request.description().strip());
        assign(assignment);
        this.dueDate = request.dueDate();
        this.priority = request.priority();
        this.status = request.status();
    }

    private void assign(Assignment assignment) {
        this.assignee = assignment.name();
        this.participantId = assignment.participantId();
        this.needsConfirmation = assignment.needsConfirmation();
    }

    public String getAssignee() {
        return assignee;
    }

    public UUID getParticipantId() {
        return participantId;
    }

    public boolean isNeedsConfirmation() {
        return needsConfirmation;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public String getDueText() {
        return dueText;
    }

    public Priority getPriority() {
        return priority;
    }

    public ActionStatus getStatus() {
        return status;
    }
}
