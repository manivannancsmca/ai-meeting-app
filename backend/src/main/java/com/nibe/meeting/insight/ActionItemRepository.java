package com.nibe.meeting.insight;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ActionItemRepository extends JpaRepository<ActionItem, UUID> {

    @EntityGraph(attributePaths = {"segment.speaker", "segment.version"})
    List<ActionItem> findByMeetingIdOrderByCreatedAt(UUID meetingId);

    @EntityGraph(attributePaths = {"segment.speaker", "segment.version"})
    Optional<ActionItem> findByIdAndMeetingIdAndRemovedFalse(UUID id, UUID meetingId);

    /** Deletes what the AI wrote and nobody touched. */
    @Modifying
    @Query("""
            delete from ActionItem a where a.meetingId = :meetingId
            and a.originalTitle is not null and a.edited = false and a.removed = false""")
    void deleteUntouched(UUID meetingId);
}
