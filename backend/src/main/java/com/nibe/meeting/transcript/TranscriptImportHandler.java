package com.nibe.meeting.transcript;

import com.nibe.meeting.file.FileStorage;
import com.nibe.meeting.file.MeetingFile;
import com.nibe.meeting.file.MeetingFileRepository;
import com.nibe.meeting.job.Job;
import com.nibe.meeting.job.JobHandler;
import com.nibe.meeting.job.JobProgress;
import com.nibe.meeting.job.JobQueue;
import com.nibe.meeting.job.JobType;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.springframework.stereotype.Component;

/** Background job: reads an uploaded transcript file and stores its segments. */
@Component
public class TranscriptImportHandler implements JobHandler {

    private final MeetingFileRepository files;
    private final FileStorage storage;
    private final TranscriptParser parser;
    private final TranscriptService transcripts;
    private final JobQueue jobs;

    public TranscriptImportHandler(MeetingFileRepository files, FileStorage storage, TranscriptParser parser,
            TranscriptService transcripts, JobQueue jobs) {
        this.files = files;
        this.storage = storage;
        this.parser = parser;
        this.transcripts = transcripts;
        this.jobs = jobs;
    }

    @Override
    public JobType type() {
        return JobType.TRANSCRIPT_IMPORT;
    }

    @Override
    public Runnable process(Job job, JobProgress progress) throws IOException {
        MeetingFile file = files.findById(job.fileId()).orElseThrow();
        List<ParsedSegment> segments;
        try (InputStream content = storage.read(file.getStorageKey()).getInputStream()) {
            segments = parser.parse(file.getFileType(), content);
        }
        return () -> {
            transcripts.addImported(job.meetingId(), job.fileId(), job.userId(), segments);
            // A transcription that ends later would silently replace the text that somebody chose to upload.
            jobs.cancel(job.meetingId(), JobType.TRANSCRIPTION,
                    "Stopped because a transcript file was uploaded. Try again if you want to replace that transcript.");
        };
    }
}
