package com.nibe.meeting.insight;

import com.nibe.meeting.common.BaseEntity;
import com.nibe.meeting.user.User;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/** One changed field of an action item. */
@Entity
@Table(name = "meeting_action_item_history")
public class ActionItemChange extends BaseEntity {

    private UUID actionItemId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "changed_by")
    private User changedBy;

    private String field;
    private String oldValue;
    private String newValue;

    protected ActionItemChange() {
    }

    ActionItemChange(UUID actionItemId, User changedBy, String field, String oldValue, String newValue) {
        this.actionItemId = actionItemId;
        this.changedBy = changedBy;
        this.field = field;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    public User getChangedBy() {
        return changedBy;
    }

    public String getField() {
        return field;
    }

    public String getOldValue() {
        return oldValue;
    }

    public String getNewValue() {
        return newValue;
    }
}
