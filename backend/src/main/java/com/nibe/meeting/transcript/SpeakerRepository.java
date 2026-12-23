package com.nibe.meeting.transcript;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpeakerRepository extends JpaRepository<Speaker, UUID> {

    List<Speaker> findByMeetingId(UUID meetingId);
}
