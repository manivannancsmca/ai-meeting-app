package com.nibe.meeting.job;

/** A permanent failure, such as an unreadable file. The message is shown to the user. */
public class JobFailedException extends RuntimeException {

    public JobFailedException(String message) {
        super(message);
    }
}
