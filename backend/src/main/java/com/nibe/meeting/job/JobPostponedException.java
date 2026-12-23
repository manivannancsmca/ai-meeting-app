package com.nibe.meeting.job;

import java.time.Duration;

/** Something the job needs is not available yet. It waits without using up an attempt. Users see the message. */
public class JobPostponedException extends RuntimeException {

    private final Duration delay;

    public JobPostponedException(String message) {
        this(message, null);
    }

    /** @param delay time until the next try, or null for the usual delay */
    public JobPostponedException(String message, Duration delay) {
        super(message);
        this.delay = delay;
    }

    Duration getDelay() {
        return delay;
    }
}
