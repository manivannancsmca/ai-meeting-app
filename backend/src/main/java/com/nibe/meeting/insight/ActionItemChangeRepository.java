package com.nibe.meeting.insight;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActionItemChangeRepository extends JpaRepository<ActionItemChange, UUID> {

    @EntityGraph(attributePaths = "changedBy")
    List<ActionItemChange> findByActionItemIdOrderByCreatedAtDesc(UUID actionItemId);
}
