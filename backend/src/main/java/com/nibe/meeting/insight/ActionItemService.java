package com.nibe.meeting.insight;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.insight.MeetingNotes.Assignment;
import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.Meeting;
import com.nibe.meeting.meeting.MeetingAccess;
import com.nibe.meeting.meeting.MeetingRepository;
import com.nibe.meeting.user.User;
import com.nibe.meeting.user.UserRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ActionItemService {

    private final ActionItemRepository items;
    private final ActionItemChangeRepository changes;
    private final MeetingAccess access;
    private final MeetingRepository meetings;
    private final PeopleService people;
    private final UserRepository users;
    private final AuditService audit;

    public ActionItemService(ActionItemRepository items, ActionItemChangeRepository changes, MeetingAccess access,
            MeetingRepository meetings, PeopleService people, UserRepository users, AuditService audit) {
        this.items = items;
        this.changes = changes;
        this.access = access;
        this.meetings = meetings;
        this.people = people;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ActionItemResponse> list(UUID meetingId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        return items.findByMeetingIdOrderByCreatedAt(meetingId).stream().filter(item -> !item.isRemoved())
                .map(ActionItemResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<ActionItemChangeResponse> history(UUID meetingId, UUID itemId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        find(meetingId, itemId);
        return changes.findByActionItemIdOrderByCreatedAtDesc(itemId).stream().map(ActionItemChangeResponse::from).toList();
    }

    public ActionItemResponse create(UUID meetingId, UUID userId, ActionItemRequest request) {
        Meeting meeting = access.require(meetingId, userId, AccessLevel.EDITOR);
        ActionItem item = items.save(new ActionItem(meetingId, request, assignment(meeting, request.assignee())));
        audit.record(userId, AuditAction.ACTION_ITEM_CHANGED, item.getId());
        return ActionItemResponse.from(item);
    }

    public ActionItemResponse update(UUID meetingId, UUID itemId, UUID userId, ActionItemRequest request) {
        Meeting meeting = access.require(meetingId, userId, AccessLevel.EDITOR);
        meetings.lock(meetingId); // new notes must not replace the item while it is being edited
        ActionItem item = find(meetingId, itemId);
        Map<String, String> before = values(item);
        Assignment assignment = assignment(meeting, request.assignee());
        // Changing only the status, for example, must not confirm an uncertain assignee by accident.
        boolean stillUncertain = item.isNeedsConfirmation() && !Boolean.TRUE.equals(request.assigneeConfirmed())
                && Objects.equals(item.getAssignee(), assignment.name());
        item.edit(request, new Assignment(assignment.name(), assignment.participantId(), stillUncertain));
        User user = users.getReferenceById(userId);
        values(item).forEach((field, value) -> {
            if (!Objects.equals(before.get(field), value)) {
                changes.save(new ActionItemChange(itemId, user, field, before.get(field), value));
            }
        });
        audit.record(userId, AuditAction.ACTION_ITEM_CHANGED, itemId);
        items.flush(); // sets the new update time
        return ActionItemResponse.from(item);
    }

    public void delete(UUID meetingId, UUID itemId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        meetings.lock(meetingId);
        ActionItem item = find(meetingId, itemId);
        if (item.isFromAi()) {
            item.remove();
        } else {
            items.delete(item);
        }
        audit.record(userId, AuditAction.ACTION_ITEM_CHANGED, itemId);
    }

    private ActionItem find(UUID meetingId, UUID itemId) {
        return items.findByIdAndMeetingIdAndRemovedFalse(itemId, meetingId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "This action item was not found. It may have been replaced by new notes."));
    }

    private Assignment assignment(Meeting meeting, String assignee) {
        if (assignee == null || assignee.isBlank()) {
            return new Assignment(null, null, false);
        }
        String name = assignee.strip();
        return people.of(meeting).stream().filter(p -> p.name().equalsIgnoreCase(name)).findFirst()
                .map(p -> new Assignment(p.name(), p.participantId(), false))
                .orElse(new Assignment(name, null, false));
    }

    private static Map<String, String> values(ActionItem item) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("title", item.getTitle());
        values.put("description", item.getDescription());
        values.put("assignee", item.getAssignee());
        values.put("dueDate", item.getDueDate() == null ? null : item.getDueDate().toString());
        values.put("priority", item.getPriority().name());
        values.put("status", item.getStatus().name());
        return values;
    }
}
