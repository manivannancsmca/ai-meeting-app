package com.nibe.meeting.speech;

import com.nibe.meeting.transcript.ParsedSegment;
import java.util.List;

/** @param language chosen or detected language code, for example "en" */
public record Transcription(String model, String language, List<ParsedSegment> segments) {
}
