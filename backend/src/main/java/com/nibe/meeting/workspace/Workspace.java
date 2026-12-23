package com.nibe.meeting.workspace;

import com.nibe.meeting.common.BaseEntity;
import com.nibe.meeting.user.User;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import org.hibernate.annotations.UpdateTimestamp;

/** The tenant boundary. Every meeting will belong to one workspace. */
@Entity
@Table(name = "workspaces")
public class Workspace extends BaseEntity {

    private String name;

    @UpdateTimestamp
    private Instant updatedAt;

    @ManyToMany
    @JoinTable(name = "workspace_members",
            joinColumns = @JoinColumn(name = "workspace_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"))
    private Set<User> members = new HashSet<>();

    protected Workspace() {
    }

    public Workspace(String name, User firstMember) {
        this.name = name;
        this.members.add(firstMember);
    }

    public String getName() {
        return name;
    }
}
