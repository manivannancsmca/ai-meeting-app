package com.nibe.meeting.meeting;

import com.nibe.meeting.common.BaseEntity;
import com.nibe.meeting.user.User;
import com.nibe.meeting.workspace.Workspace;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "meetings")
public class Meeting extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workspace_id")
    private Workspace workspace;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private User owner;

    private String title;
    private String description;
    private LocalDate meetingDate;
    private Instant archivedAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected Meeting() {
    }

    public Meeting(Workspace workspace, User owner) {
        this.workspace = workspace;
        this.owner = owner;
    }

    public void describe(String title, String description, LocalDate meetingDate) {
        this.title = title;
        this.description = description;
        this.meetingDate = meetingDate;
    }

    public void setArchived(boolean archived) {
        this.archivedAt = !archived ? null : archivedAt == null ? Instant.now() : archivedAt;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    public User getOwner() {
        return owner;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public LocalDate getMeetingDate() {
        return meetingDate;
    }
}
