package com.nibe.meeting.insight;

import com.nibe.meeting.insight.MeetingNotes.Choice;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "meeting_decisions")
public class Decision extends MeetingItem {

    private String owner;

    @Enumerated(EnumType.STRING)
    private DecisionCategory category;

    @Enumerated(EnumType.STRING)
    private DecisionType type;

    protected Decision() {
    }

    Decision(UUID meetingId, Choice found) {
        super(meetingId, found.segment(), found.title(), found.description());
        this.owner = found.owner();
        this.category = found.category();
        this.type = found.type();
    }

    Decision(UUID meetingId, DecisionRequest request) {
        super(meetingId, null, request.title().strip(), null);
        edit(request);
    }

    void edit(DecisionRequest request) {
        edit(request.title().strip(), blankToNull(request.description()));
        this.owner = blankToNull(request.owner());
        this.category = request.category();
        this.type = request.type();
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    public String getOwner() {
        return owner;
    }

    public DecisionCategory getCategory() {
        return category;
    }

    public DecisionType getType() {
        return type;
    }
}
