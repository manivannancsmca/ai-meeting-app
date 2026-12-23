package com.nibe.meeting.job;

/** @param progress percent done, or null when unknown */
public record LatestJob(JobStatus status, Integer progress) {
}
