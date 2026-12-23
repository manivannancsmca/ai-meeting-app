package com.nibe.meeting.audit;

import com.nibe.meeting.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
public class AuditLog extends BaseEntity {

    private UUID userId;

    @Enumerated(EnumType.STRING)
    private AuditAction action;

    private UUID targetId;

    protected AuditLog() {
    }

    public AuditLog(UUID userId, AuditAction action, UUID targetId) {
        this.userId = userId;
        this.action = action;
        this.targetId = targetId;
    }
}
