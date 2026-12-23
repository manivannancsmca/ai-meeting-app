package com.nibe.meeting.insight;

import com.nibe.meeting.job.Job;
import com.nibe.meeting.job.JobFailedException;
import com.nibe.meeting.job.JobHandler;
import com.nibe.meeting.job.JobPostponedException;
import com.nibe.meeting.job.JobProgress;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.llm.LlmBudgetException;
import com.nibe.meeting.llm.LlmFailedException;
import com.nibe.meeting.llm.LlmUnavailableException;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Background job: writes the summary, action items and decisions of a meeting. */
@Component
public class MeetingNotesHandler implements JobHandler {

    /** Often enough to notice a new day or a changed limit. */
    private static final Duration BUDGET_DELAY = Duration.ofMinutes(5);

    private final SummaryService summaries;
    private final InsightGenerator generator;

    public MeetingNotesHandler(SummaryService summaries, InsightGenerator generator) {
        this.summaries = summaries;
        this.generator = generator;
    }

    @Override
    public JobType type() {
        return JobType.MEETING_NOTES;
    }

    @Override
    public Runnable process(Job job, JobProgress progress) {
        MeetingSource source = summaries.loadSource(job.meetingId());
        try {
            MeetingNotes notes = generator.generate(source, job.userId(), progress);
            return () -> summaries.save(source, notes);
        } catch (LlmBudgetException e) {
            // The answers so far are kept in NotesCache, so the notes continue where they stopped.
            throw new JobPostponedException(e.getMessage() + " The notes will then continue.", BUDGET_DELAY);
        } catch (LlmUnavailableException e) {
            throw new JobPostponedException(e.getMessage());
        } catch (LlmFailedException e) {
            throw new JobFailedException(e.getMessage());
        }
    }
}
