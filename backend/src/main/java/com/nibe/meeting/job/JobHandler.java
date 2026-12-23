package com.nibe.meeting.job;

/** Does the work of one job type. */
public interface JobHandler {

    JobType type();

    /**
     * Does the slow work outside a database transaction and returns the database changes to make.
     * The worker saves those changes and marks the job as completed in one transaction, so a job
     * that runs twice after a crash cannot store its result twice.
     *
     * @throws JobFailedException    when trying again cannot help
     * @throws JobPostponedException when something it needs is not available yet
     */
    Runnable process(Job job, JobProgress progress) throws Exception;
}
