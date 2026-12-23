package com.nibe.meeting.speech;

import com.nibe.meeting.job.JobPostponedException;
import com.nibe.meeting.job.JobProgress;
import com.nibe.meeting.transcript.ParsedSegment;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** Replaces the speech model in tests. The content of the recording decides what happens. */
@Component
@ConditionalOnProperty(name = "app.speech.provider", havingValue = "fake")
public class FakeSpeechProvider implements SpeechToTextProvider {

    volatile boolean offline;
    public volatile boolean endlessWorkStopped;

    @Override
    public Transcription transcribe(Resource recording, String language, JobProgress progress) throws IOException {
        String content = recording.getContentAsString(StandardCharsets.ISO_8859_1);
        if (content.contains("needs-service") && offline) {
            throw new JobPostponedException("Waiting for the speech service.");
        }
        if (content.contains("endless")) {
            endlessWorkStopped = false;
            try {
                for (int i = 0; i < 1000; i++) {
                    progress.report(42);
                    Thread.sleep(20);
                }
            } catch (InterruptedException e) {
                throw new IOException(e);
            } finally {
                endlessWorkStopped = true;
            }
        }
        return new Transcription("fake-model", language == null ? "en" : language, content.contains("silence") ? List.of() : List.of(
                new ParsedSegment(null, 0L, 1500L, "Good morning.", 0.95f),
                new ParsedSegment(null, 1500L, 4000L, "We ship on Fryday.", 0.4f),
                new ParsedSegment(null, 4000L, 5000L, "Uh.", 0.3f)));
    }
}
