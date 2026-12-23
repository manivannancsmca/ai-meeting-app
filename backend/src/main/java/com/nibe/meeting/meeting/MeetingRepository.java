package com.nibe.meeting.meeting;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MeetingRepository extends JpaRepository<Meeting, UUID> {

    /** Meetings the user owns or has access to. The search text must be lower case; empty matches all. */
    @EntityGraph(attributePaths = "owner")
    @Query("""
            select m from Meeting m
            where (m.owner.id = :userId or exists (
                    select 1 from Participant p
                    where p.meeting = m and p.user.id = :userId
                      and p.access <> com.nibe.meeting.meeting.AccessLevel.NONE))
              and locate(:search, lower(m.title)) > 0
              and ((:archived = true and m.archivedAt is not null) or (:archived = false and m.archivedAt is null))
            """)
    Page<Meeting> findVisible(UUID userId, String search, boolean archived, Pageable pageable);

    /** Until the transaction ends, others who lock the same meeting wait. */
    @Query(value = "select id from meetings where id = :meetingId for no key update", nativeQuery = true)
    Optional<UUID> lock(UUID meetingId);
}
