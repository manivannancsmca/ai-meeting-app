package com.nibe.meeting.job;

public enum JobType {
    TRANSCRIPT_IMPORT(Lane.QUICK),
    TRANSCRIPTION(Lane.SPEECH),
    MEETING_NOTES(Lane.LANGUAGE_MODEL),
    SEARCH_INDEX(Lane.INDEX);

    /** Each lane runs one job at a time and never waits for the others. */
    enum Lane {
        QUICK,
        SPEECH,
        LANGUAGE_MODEL,
        INDEX
    }

    private final Lane lane;

    JobType(Lane lane) {
        this.lane = lane;
    }

    Lane lane() {
        return lane;
    }
}
