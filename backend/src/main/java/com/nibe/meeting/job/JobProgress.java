package com.nibe.meeting.job;

/** Lets a long job tell users how far it is. */
public interface JobProgress {

    /** @throws JobStoppedException when the job no longer needs to run, for example because its meeting was deleted */
    void report(int percent);
}
