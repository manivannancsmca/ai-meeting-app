package com.nibe.meeting.job;

import java.util.UUID;

/**
 * A job claimed by a worker. The claim id proves that this worker still owns the job.
 *
 * @param userId the person who started it; its use of language models counts for their budget
 */
public record Job(UUID id, UUID meetingId, UUID fileId, UUID userId, JobType type, int attempts, UUID claimId) {
}
