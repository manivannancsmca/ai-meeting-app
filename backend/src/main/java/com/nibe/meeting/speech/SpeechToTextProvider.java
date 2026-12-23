package com.nibe.meeting.speech;

import com.nibe.meeting.job.JobProgress;
import java.io.IOException;
import org.springframework.core.io.Resource;

/** Turns a recording into text. To add a provider, implement this and select it with app.speech.provider. */
public interface SpeechToTextProvider {

    /**
     * @throws com.nibe.meeting.job.JobFailedException    when the recording itself is the problem
     * @throws com.nibe.meeting.job.JobPostponedException when the provider is not available at the moment
     */
    Transcription transcribe(Resource recording, JobProgress progress) throws IOException;
}
