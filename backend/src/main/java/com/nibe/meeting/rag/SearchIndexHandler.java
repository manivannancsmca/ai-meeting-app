package com.nibe.meeting.rag;

import com.nibe.meeting.common.Sha256;
import com.nibe.meeting.job.Job;
import com.nibe.meeting.job.JobHandler;
import com.nibe.meeting.job.JobPostponedException;
import com.nibe.meeting.job.JobProgress;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.llm.Embedder;
import com.nibe.meeting.llm.LlmUnavailableException;
import com.nibe.meeting.meeting.MeetingRepository;
import com.nibe.meeting.rag.SearchIndex.Vector;
import com.nibe.meeting.rag.TranscriptChunker.Chunk;
import com.nibe.meeting.transcript.TranscriptSegment;
import com.nibe.meeting.transcript.TranscriptSegmentRepository;
import com.nibe.meeting.transcript.TranscriptVersion;
import com.nibe.meeting.transcript.TranscriptVersionRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Background job: makes the current transcript of a meeting searchable. Text that did not change keeps its vector. */
@Component
class SearchIndexHandler implements JobHandler {

    private static final int BATCH = 8;

    private final MeetingRepository meetings;
    private final TranscriptVersionRepository versions;
    private final TranscriptSegmentRepository segments;
    private final Embedder embedder;
    private final SearchIndex index;

    SearchIndexHandler(MeetingRepository meetings, TranscriptVersionRepository versions,
            TranscriptSegmentRepository segments, Embedder embedder, SearchIndex index) {
        this.meetings = meetings;
        this.versions = versions;
        this.segments = segments;
        this.embedder = embedder;
        this.index = index;
    }

    @Override
    public JobType type() {
        return JobType.SEARCH_INDEX;
    }

    @Override
    public Runnable process(Job job, JobProgress progress) {
        Optional<TranscriptVersion> version = versions.findFirstByMeetingIdOrderByVersionNumberDesc(job.meetingId());
        if (version.isEmpty()) {
            return () -> { };
        }
        String title = meetings.findById(job.meetingId()).orElseThrow().getTitle();
        List<TranscriptSegment> lines = segments.findByVersionIdOrderByPosition(version.get().getId());
        List<Chunk> chunks = TranscriptChunker.split(lines);
        // With the title, "the budget of the office move" is found although nobody says "office move" in that part.
        List<String> texts = chunks.stream().map(chunk -> title + "\n" + chunk.text()).toList();
        Map<String, String> vectors = index.findVectors(job.meetingId(), embedder.model());
        List<String> changed = texts.stream().distinct().filter(text -> !vectors.containsKey(Sha256.of(text))).toList();
        try {
            for (int i = 0; i < changed.size(); i += BATCH) {
                progress.report(100 * i / changed.size());
                List<String> batch = changed.subList(i, Math.min(changed.size(), i + BATCH));
                List<float[]> found = embedder.embed(batch);
                for (int j = 0; j < batch.size(); j++) {
                    vectors.put(Sha256.of(batch.get(j)), Arrays.toString(found.get(j)));
                }
            }
        } catch (LlmUnavailableException e) {
            throw new JobPostponedException(e.getMessage());
        }
        List<Vector> result = texts.stream().map(Sha256::of).map(hash -> new Vector(hash, vectors.get(hash))).toList();
        return () -> index.replace(version.get().getId(), title, embedder.model(), chunks, result);
    }
}
