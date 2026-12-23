package com.nibe.meeting.transcript;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.job.JobQueue;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.MeetingAccess;
import com.nibe.meeting.meeting.MeetingRepository;
import com.nibe.meeting.transcript.TranscriptEditRequest.Edit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class TranscriptService {

    private final TranscriptVersionRepository versions;
    private final TranscriptSegmentRepository segments;
    private final SpeakerRepository speakers;
    private final MeetingRepository meetings;
    private final MeetingAccess access;
    private final AuditService audit;
    private final JobQueue jobs;

    public TranscriptService(TranscriptVersionRepository versions, TranscriptSegmentRepository segments,
            SpeakerRepository speakers, MeetingRepository meetings, MeetingAccess access, AuditService audit,
            JobQueue jobs) {
        this.versions = versions;
        this.segments = segments;
        this.speakers = speakers;
        this.meetings = meetings;
        this.access = access;
        this.audit = audit;
        this.jobs = jobs;
    }

    @Transactional(readOnly = true)
    public Optional<TranscriptResponse> getCurrent(UUID meetingId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        return findCurrent(meetingId).map(version -> TranscriptResponse.from(version, segmentsOf(version)));
    }

    @Transactional(readOnly = true)
    public List<TranscriptVersionInfo> getHistory(UUID meetingId, UUID userId) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        return versions.findHistory(meetingId);
    }

    @Transactional(readOnly = true)
    public TranscriptChanges getChanges(UUID meetingId, UUID userId, int versionNumber) {
        access.require(meetingId, userId, AccessLevel.VIEWER);
        List<ParsedSegment> lines = linesOf(find(meetingId, versionNumber));
        List<ParsedSegment> before = versionNumber == 1 ? lines : linesOf(find(meetingId, versionNumber - 1));
        return TranscriptChanges.from(versionNumber, TranscriptDiff.compare(before, lines));
    }

    /** @param userId the person who uploaded the file */
    public void addImported(UUID meetingId, UUID fileId, UUID userId, List<ParsedSegment> parsed) {
        save(TranscriptVersion.imported(meetingId, fileId), userId, parsed);
    }

    /** @param userId the person who started the transcription */
    public void addTranscribed(UUID meetingId, UUID fileId, UUID userId, String language, String model,
            List<ParsedSegment> parsed) {
        save(TranscriptVersion.transcribed(meetingId, fileId, language, model), userId, parsed);
    }

    /**
     * Applies corrections and stores the result as a new version, so the original is never lost.
     */
    public TranscriptResponse edit(UUID meetingId, UUID userId, TranscriptEditRequest request) {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        meetings.lock(meetingId);
        TranscriptVersion base = findCurrent(meetingId)
                .filter(version -> version.getVersionNumber() == request.baseVersion())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                        "The transcript changed while you were editing. Load the page again and repeat your corrections."));

        Map<UUID, Edit> edits = new HashMap<>();
        request.edits().forEach(edit -> edits.put(edit.segmentId(), edit));
        List<ParsedSegment> result = new ArrayList<>();
        for (TranscriptSegment segment : segmentsOf(base)) {
            Edit edit = edits.remove(segment.getId());
            if (edit == null) {
                result.add(segment.toParsed());
            } else if (!Boolean.TRUE.equals(edit.removed())) {
                result.add(apply(edit, segment.toParsed()));
            }
        }
        if (!edits.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A corrected line does not belong to this transcript.");
        }
        if (result.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A transcript needs at least one line.");
        }
        return save(base.editedBy(userId), userId, result);
    }

    public TranscriptResponse restore(UUID meetingId, UUID userId, int versionNumber) {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        TranscriptVersion old = find(meetingId, versionNumber);
        return save(old.restoredBy(userId), userId, linesOf(old));
    }

    private static ParsedSegment apply(Edit edit, ParsedSegment old) {
        String speaker = edit.speaker() == null || edit.speaker().isBlank() ? null : edit.speaker().strip();
        if (edit.text() == null) {
            return new ParsedSegment(speaker, old.startMs(), old.endMs(), old.text(), old.confidence());
        }
        if (edit.text().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A line cannot be empty. Remove it instead.");
        }
        // No confidence: a person wrote this text, not the speech model.
        return new ParsedSegment(speaker, old.startMs(), old.endMs(), edit.text().replace("\0", "").strip());
    }

    private TranscriptVersion find(UUID meetingId, int versionNumber) {
        return versions.findByMeetingIdAndVersionNumber(meetingId, versionNumber).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, "This version was not found."));
    }

    private Optional<TranscriptVersion> findCurrent(UUID meetingId) {
        return versions.findFirstByMeetingIdOrderByVersionNumberDesc(meetingId);
    }

    private List<TranscriptSegment> segmentsOf(TranscriptVersion version) {
        return segments.findByVersionIdOrderByPosition(version.getId());
    }

    private List<ParsedSegment> linesOf(TranscriptVersion version) {
        return segmentsOf(version).stream().map(TranscriptSegment::toParsed).toList();
    }

    /**
     * Stores the next version and starts the work that depends on it. Earlier versions are kept. If the text is the
     * same as before, nothing happens. Only a transcribed recording always counts, because it can be another recording.
     */
    private TranscriptResponse save(TranscriptVersion version, UUID userId, List<ParsedSegment> parsed) {
        UUID meetingId = version.getMeetingId();
        meetings.lock(meetingId); // two versions saved at the same time must not get the same number
        Optional<TranscriptVersion> current = findCurrent(meetingId);
        if (current.isPresent() && version.getOrigin() != TranscriptOrigin.SPEECH && linesOf(current.get()).equals(parsed)) {
            return TranscriptResponse.from(current.get(), segmentsOf(current.get()));
        }
        version.setVersionNumber(current.map(TranscriptVersion::getVersionNumber).orElse(0) + 1);
        versions.save(version);

        Map<String, Speaker> byLabel = speakers.findByMeetingId(meetingId).stream()
                .collect(Collectors.toMap(Speaker::getLabel, Function.identity()));
        List<TranscriptSegment> rows = new ArrayList<>(parsed.size());
        for (ParsedSegment segment : parsed) {
            Speaker speaker = segment.speaker() == null ? null : byLabel.computeIfAbsent(
                    segment.speaker(), label -> speakers.save(new Speaker(meetingId, label)));
            rows.add(new TranscriptSegment(version, speaker, rows.size(), segment));
        }
        jobs.addUnlessWaiting(meetingId, userId, JobType.SEARCH_INDEX);
        if (version.getCreatedBy() == null) {
            jobs.addUnlessWaiting(meetingId, userId, JobType.MEETING_NOTES);
        } else {
            // The notes wait until a user asks for them: they take minutes, and more corrections often follow.
            audit.record(version.getCreatedBy(), version.getOrigin() == TranscriptOrigin.RESTORE
                    ? AuditAction.TRANSCRIPT_RESTORED : AuditAction.TRANSCRIPT_EDITED, meetingId);
        }
        return TranscriptResponse.from(version, segments.saveAll(rows));
    }
}
