package com.nibe.meeting.file;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeetingFileRepository extends JpaRepository<MeetingFile, UUID> {

    List<MeetingFile> findByMeetingIdOrderByCreatedAtDesc(UUID meetingId);

    boolean existsByMeetingIdAndSha256(UUID meetingId, String sha256);
}
