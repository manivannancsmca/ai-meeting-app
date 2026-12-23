package com.nibe.meeting.insight;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SummaryRepository extends JpaRepository<Summary, UUID> {

    /** The highest version number, or 0. */
    @Query("select coalesce(max(s.versionNumber), 0) from Summary s where s.meetingId = :meetingId")
    int findLatestVersion(UUID meetingId);

    /** Newest first. */
    @Query("""
            select new com.nibe.meeting.insight.SummaryInfo(s.versionNumber, v.versionNumber, s.llmModel, s.createdAt)
            from Summary s join s.transcriptVersion v
            where s.meetingId = :meetingId order by s.versionNumber desc
            """)
    List<SummaryInfo> findHistory(UUID meetingId);

    boolean existsByTranscriptVersionId(UUID transcriptVersionId);

    @EntityGraph(attributePaths = {"transcriptVersion", "points.segment.speaker", "points.segment.version"})
    Optional<Summary> findByMeetingIdAndVersionNumber(UUID meetingId, int versionNumber);
}
