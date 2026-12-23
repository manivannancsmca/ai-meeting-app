package com.nibe.meeting.transcript;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TranscriptSegmentRepository extends JpaRepository<TranscriptSegment, UUID> {

    @EntityGraph(attributePaths = "speaker")
    List<TranscriptSegment> findByVersionIdOrderByPosition(UUID versionId);
}
