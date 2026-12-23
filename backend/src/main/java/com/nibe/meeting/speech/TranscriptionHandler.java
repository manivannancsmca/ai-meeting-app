package com.nibe.meeting.speech;

import com.nibe.meeting.file.FileStorage;
import com.nibe.meeting.file.MeetingFile;
import com.nibe.meeting.file.MeetingFileRepository;
import com.nibe.meeting.job.Job;
import com.nibe.meeting.job.JobFailedException;
import com.nibe.meeting.job.JobHandler;
import com.nibe.meeting.job.JobProgress;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.transcript.ParsedSegment;
import com.nibe.meeting.transcript.TranscriptService;
import java.io.IOException;
import java.util.List;
import org.springframework.stereotype.Component;

/** Background job: turns a recording into a transcript. */
@Component
public class TranscriptionHandler implements JobHandler {

    private final MeetingFileRepository files;
    private final FileStorage storage;
    private final SpeechToTextProvider speech;
    private final TranscriptService transcripts;

    public TranscriptionHandler(MeetingFileRepository files, FileStorage storage, SpeechToTextProvider speech,
            TranscriptService transcripts) {
        this.files = files;
        this.storage = storage;
        this.speech = speech;
        this.transcripts = transcripts;
    }

    @Override
    public JobType type() {
        return JobType.TRANSCRIPTION;
    }

    @Override
    public Runnable process(Job job, JobProgress progress) throws IOException {
        MeetingFile file = files.findById(job.fileId()).orElseThrow();
        Transcription result = speech.transcribe(storage.read(file.getStorageKey()), file.getLanguage(), progress);
        List<ParsedSegment> segments = result.segments().stream().filter(s -> !s.text().isBlank()).toList();
        if (segments.isEmpty()) {
            throw new JobFailedException("No speech was found in this recording.");
        }
        return () -> transcripts.addTranscribed(job.meetingId(), job.fileId(), job.userId(), result.language(), result.model(),
                segments);
    }
}
