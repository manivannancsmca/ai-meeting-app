package com.nibe.meeting.meeting;

import com.nibe.meeting.common.BaseEntity;
import com.nibe.meeting.user.User;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "meeting_participants")
public class Participant extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "meeting_id")
    private Meeting meeting;

    /** Empty for people without an account. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    private String displayName;

    @Enumerated(EnumType.STRING)
    private AccessLevel access;

    protected Participant() {
    }

    public Participant(Meeting meeting, User user, String displayName, AccessLevel access) {
        this.meeting = meeting;
        this.user = user;
        this.displayName = displayName;
        this.access = access;
    }

    public User getUser() {
        return user;
    }

    public String getDisplayName() {
        return displayName;
    }

    public AccessLevel getAccess() {
        return access;
    }

    public void setAccess(AccessLevel access) {
        this.access = access;
    }
}
