package com.nibe.meeting.audit;

import java.util.UUID;
import org.springframework.stereotype.Service;

/** Records who did what. Joins the caller's transaction. Never pass personal data or meeting content. */
@Service
public class AuditService {

    private final AuditLogRepository logs;

    public AuditService(AuditLogRepository logs) {
        this.logs = logs;
    }

    public void record(UUID userId, AuditAction action, UUID targetId) {
        logs.save(new AuditLog(userId, action, targetId));
    }
}
