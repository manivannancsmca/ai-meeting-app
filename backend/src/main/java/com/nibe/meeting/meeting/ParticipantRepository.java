package com.nibe.meeting.meeting;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParticipantRepository extends JpaRepository<Participant, UUID> {

    @EntityGraph(attributePaths = "user")
    List<Participant> findByMeetingIdOrderByCreatedAt(UUID meetingId);

    Optional<Participant> findByMeetingIdAndUserId(UUID meetingId, UUID userId);

    Optional<Participant> findByIdAndMeetingId(UUID id, UUID meetingId);
}
