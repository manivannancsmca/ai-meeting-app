package com.nibe.meeting.insight;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.MeetingAccess;
import com.nibe.meeting.meeting.MeetingRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class DecisionService {

    private final DecisionRepository decisions;
    private final MeetingAccess access;
    private final MeetingRepository meetings;
    private final AuditService audit;

    public DecisionService(DecisionRepository decisions, MeetingAccess access, MeetingRepository meetings, AuditService audit) {
        this.decisions = decisions;
        this.access = access;
        this.meetings = meetings;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<DecisionResponse> list(UUID meetingId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        return decisions.findByMeetingIdOrderByCreatedAt(meetingId).stream().filter(d -> !d.isRemoved())
                .map(DecisionResponse::from).toList();
    }

    public DecisionResponse create(UUID meetingId, UUID userId, DecisionRequest request) {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        Decision decision = decisions.save(new Decision(meetingId, request));
        audit.record(userId, AuditAction.DECISION_CHANGED, decision.getId());
        return DecisionResponse.from(decision);
    }

    public DecisionResponse update(UUID meetingId, UUID decisionId, UUID userId, DecisionRequest request) {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        meetings.lock(meetingId); // new notes must not replace the decision while it is being edited
        Decision decision = find(meetingId, decisionId);
        decision.edit(request);
        audit.record(userId, AuditAction.DECISION_CHANGED, decisionId);
        decisions.flush(); // sets the new update time
        return DecisionResponse.from(decision);
    }

    public void delete(UUID meetingId, UUID decisionId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        meetings.lock(meetingId);
        Decision decision = find(meetingId, decisionId);
        if (decision.isFromAi()) {
            decision.remove();
        } else {
            decisions.delete(decision);
        }
        audit.record(userId, AuditAction.DECISION_CHANGED, decisionId);
    }

    private Decision find(UUID meetingId, UUID decisionId) {
        return decisions.findByIdAndMeetingIdAndRemovedFalse(decisionId, meetingId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "This decision was not found. It may have been replaced by new notes."));
    }
}
