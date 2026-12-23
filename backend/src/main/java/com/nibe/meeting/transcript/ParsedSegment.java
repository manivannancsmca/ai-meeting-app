package com.nibe.meeting.transcript;

/** One piece of speech. Speaker, times and confidence (0 to 1) are null when the source does not state them. */
public record ParsedSegment(String speaker, Long startMs, Long endMs, String text, Float confidence) {

    public ParsedSegment(String speaker, Long startMs, Long endMs, String text) {
        this(speaker, startMs, endMs, text, null);
    }
}
