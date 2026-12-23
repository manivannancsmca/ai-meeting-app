package com.nibe.meeting.transcript;

/** How a transcript version was made. */
public enum TranscriptOrigin {
    IMPORT,
    SPEECH,
    EDIT,
    /** An earlier version was made the current one again. */
    RESTORE
}
