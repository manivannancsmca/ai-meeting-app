package com.nibe.meeting.job;

import java.util.UUID;

/**
 * What users see about a job.
 *
 * @param progress percent done, or null when unknown
 * @param message  why the job failed or is waiting, or null
 */
public record JobView(UUID id, UUID fileId, JobStatus status, Integer progress, String message) {
}
