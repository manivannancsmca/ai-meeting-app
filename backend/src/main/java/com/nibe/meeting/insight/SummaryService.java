package com.nibe.meeting.insight;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.insight.MeetingSource.Person;
import com.nibe.meeting.job.JobQueue;
import com.nibe.meeting.job.JobStatus;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.job.JobView;
import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.Meeting;
import com.nibe.meeting.meeting.MeetingAccess;
import com.nibe.meeting.meeting.MeetingRepository;
import com.nibe.meeting.transcript.TranscriptSegment;
import com.nibe.meeting.transcript.TranscriptSegmentRepository;
import com.nibe.meeting.transcript.TranscriptVersion;
import com.nibe.meeting.transcript.TranscriptVersionRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SummaryService {

    private final SummaryRepository summaries;
    private final ActionItemRepository actionItems;
    private final DecisionRepository decisions;
    private final TranscriptVersionRepository versions;
    private final TranscriptSegmentRepository segments;
    private final MeetingRepository meetings;
    private final MeetingAccess access;
    private final PeopleService people;
    private final NotesCache cache;
    private final JobQueue jobs;
    private final AuditService audit;

    public SummaryService(SummaryRepository summaries, ActionItemRepository actionItems, DecisionRepository decisions,
            TranscriptVersionRepository versions, TranscriptSegmentRepository segments, MeetingRepository meetings,
            MeetingAccess access, PeopleService people, NotesCache cache, JobQueue jobs, AuditService audit) {
        this.summaries = summaries;
        this.actionItems = actionItems;
        this.decisions = decisions;
        this.versions = versions;
        this.segments = segments;
        this.meetings = meetings;
        this.access = access;
        this.people = people;
        this.cache = cache;
        this.jobs = jobs;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public SummaryState getCurrent(UUID meetingId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        JobView job = jobs.findLatest(meetingId, JobType.MEETING_NOTES).orElse(null);
        Optional<Summary> summary = summaries.findByMeetingIdAndVersionNumber(meetingId, summaries.findLatestVersion(meetingId));
        boolean outdated = summary.isPresent() && currentTranscript(meetingId)
                .filter(v -> v.getVersionNumber() > summary.get().getTranscriptVersion().getVersionNumber()).isPresent();
        return new SummaryState(job, outdated, summary.map(SummaryResponse::from).orElse(null));
    }

    @Transactional(readOnly = true)
    public List<SummaryInfo> getHistory(UUID meetingId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        return summaries.findHistory(meetingId);
    }

    @Transactional(readOnly = true)
    public SummaryResponse getVersion(UUID meetingId, UUID userId, int versionNumber) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        return summaries.findByMeetingIdAndVersionNumber(meetingId, versionNumber).map(SummaryResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "This summary was not found."));
    }

    /**
     * Starts writing new notes from the current transcript. After a correction, only the changed parts are sent to the
     * model again. If the transcript has not changed, the user wants a new attempt, and everything is sent.
     */
    public void requestNew(UUID meetingId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        meetings.lock(meetingId);
        TranscriptVersion transcript = currentTranscript(meetingId).orElseThrow(
                () -> new ApiException(HttpStatus.CONFLICT, "This meeting has no transcript yet."));
        boolean active = jobs.findLatest(meetingId, JobType.MEETING_NOTES)
                .filter(job -> job.status() == JobStatus.QUEUED || job.status() == JobStatus.RUNNING).isPresent();
        if (active) {
            throw new ApiException(HttpStatus.CONFLICT, "The summary is already being written.");
        }
        if (summaries.existsByTranscriptVersionId(transcript.getId())) {
            cache.clear(meetingId);
        }
        jobs.add(meetingId, null, userId, JobType.MEETING_NOTES);
        audit.record(userId, AuditAction.NOTES_REQUESTED, meetingId);
    }

    @Transactional(readOnly = true)
    MeetingSource loadSource(UUID meetingId) {
        Meeting meeting = meetings.findById(meetingId).orElseThrow();
        TranscriptVersion version = currentTranscript(meetingId).orElseThrow();
        List<TranscriptSegment> lines = segments.findByVersionIdOrderByPosition(version.getId());
        List<Person> known = people.of(meeting);
        lines.stream().filter(s -> s.getSpeaker() != null).map(s -> s.getSpeaker().getLabel()).distinct()
                .filter(name -> Evidence.find(name, known).isEmpty())
                .forEach(name -> known.add(new Person(name, null)));
        return new MeetingSource(meetingId, version.getId(), meeting.getTitle(), meeting.getMeetingDate(), known, lines);
    }

    /** Stores a new summary version and replaces the action items and decisions that nobody has touched. */
    void save(MeetingSource source, MeetingNotes notes) {
        UUID meetingId = source.meetingId();
        meetings.lock(meetingId);
        summaries.save(new Summary(meetingId, versions.getReferenceById(source.transcriptVersionId()),
                summaries.findLatestVersion(meetingId) + 1, notes));

        actionItems.deleteUntouched(meetingId);
        List<ActionItem> keptActions = actionItems.findByMeetingIdOrderByCreatedAt(meetingId);
        actionItems.saveAll(notes.actions().stream()
                .filter(found -> keptActions.stream().noneMatch(kept -> kept.isSameAs(found.segment(), found.title())))
                .map(found -> new ActionItem(meetingId, found)).toList());

        decisions.deleteUntouched(meetingId);
        List<Decision> keptDecisions = decisions.findByMeetingIdOrderByCreatedAt(meetingId);
        decisions.saveAll(notes.decisions().stream()
                .filter(found -> keptDecisions.stream().noneMatch(kept -> kept.isSameAs(found.segment(), found.title())))
                .map(found -> new Decision(meetingId, found)).toList());
    }

    private Optional<TranscriptVersion> currentTranscript(UUID meetingId) {
        return versions.findFirstByMeetingIdOrderByVersionNumberDesc(meetingId);
    }
}
