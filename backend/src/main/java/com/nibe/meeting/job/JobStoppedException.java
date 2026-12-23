package com.nibe.meeting.job;

/** The job was cancelled, deleted or taken over by another worker, so its result is not wanted any more. */
public class JobStoppedException extends RuntimeException {
}
