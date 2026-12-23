package com.nibe.meeting.transcript;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TranscriptVersionRepository extends JpaRepository<TranscriptVersion, UUID> {

    Optional<TranscriptVersion> findFirstByMeetingIdOrderByVersionNumberDesc(UUID meetingId);

    Optional<TranscriptVersion> findByMeetingIdAndVersionNumber(UUID meetingId, int versionNumber);

    /** Newest first. People and files that were deleted since are left empty. */
    @Query("""
            select new com.nibe.meeting.transcript.TranscriptVersionInfo(
                v.versionNumber, v.origin, v.restoredVersion, u.displayName, f.originalName, v.createdAt)
            from TranscriptVersion v
            left join User u on u.id = v.createdBy
            left join MeetingFile f on f.id = v.sourceFileId
            where v.meetingId = :meetingId order by v.versionNumber desc
            """)
    List<TranscriptVersionInfo> findHistory(UUID meetingId);
}
