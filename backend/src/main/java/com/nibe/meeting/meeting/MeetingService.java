package com.nibe.meeting.meeting;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.common.PageResponse;
import com.nibe.meeting.file.FileStorage;
import com.nibe.meeting.job.JobQueue;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.meeting.dto.MeetingListItem;
import com.nibe.meeting.meeting.dto.MeetingRequest;
import com.nibe.meeting.meeting.dto.MeetingResponse;
import com.nibe.meeting.meeting.dto.ParticipantResponse;
import com.nibe.meeting.user.UserRepository;
import com.nibe.meeting.workspace.WorkspaceRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@Transactional
public class MeetingService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "meetingDate", "createdAt");

    private final MeetingRepository meetings;
    private final ParticipantRepository participants;
    private final MeetingAccess access;
    private final UserRepository users;
    private final WorkspaceRepository workspaces;
    private final JobQueue jobs;
    private final FileStorage storage;
    private final AuditService audit;

    public MeetingService(MeetingRepository meetings, ParticipantRepository participants, MeetingAccess access,
            UserRepository users, WorkspaceRepository workspaces, JobQueue jobs, FileStorage storage,
            AuditService audit) {
        this.meetings = meetings;
        this.participants = participants;
        this.access = access;
        this.users = users;
        this.workspaces = workspaces;
        this.jobs = jobs;
        this.storage = storage;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<MeetingListItem> list(UUID userId, String search, boolean archived, int page, int size) {
        Page<Meeting> result = meetings.findVisible(
                userId, search.strip().toLowerCase(Locale.ROOT), archived, PageRequest.of(page, size, NEWEST_FIRST));
        var latest = jobs.latestJobs(result.map(Meeting::getId).getContent());
        List<MeetingListItem> items = result.map(m -> new MeetingListItem(m.getId(), m.getTitle(),
                m.getMeetingDate(), m.getOwner().getDisplayName(), latest.get(m.getId()))).getContent();
        return new PageResponse<>(items, page, result.getTotalPages(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public MeetingResponse get(UUID meetingId, UUID userId) {
        return toResponse(access.require(meetingId, userId, AccessLevel.VIEWER), userId);
    }

    public MeetingResponse create(UUID userId, MeetingRequest request) {
        var workspace = workspaces.findFirstByMembersIdOrderByCreatedAt(userId).orElseThrow();
        Meeting meeting = new Meeting(workspace, users.getReferenceById(userId));
        apply(meeting, request);
        meetings.save(meeting);
        audit.record(userId, AuditAction.MEETING_CREATED, meeting.getId());
        return toResponse(meeting, userId);
    }

    public MeetingResponse update(UUID meetingId, UUID userId, MeetingRequest request) {
        Meeting meeting = access.require(meetingId, userId, AccessLevel.EDITOR);
        String oldTitle = meeting.getTitle();
        apply(meeting, request);
        if (!meeting.getTitle().equals(oldTitle)) {
            jobs.addUnlessWaiting(meetingId, userId, JobType.SEARCH_INDEX); // the title is part of the index
        }
        return toResponse(meeting, userId);
    }

    /** Only for the owner, because it changes the list of everybody who can see the meeting. */
    public MeetingResponse setArchived(UUID meetingId, UUID userId, boolean archived) {
        Meeting meeting = access.require(meetingId, userId, AccessLevel.OWNER);
        if (meeting.isArchived() != archived) {
            meeting.setArchived(archived);
            audit.record(userId, archived ? AuditAction.MEETING_ARCHIVED : AuditAction.MEETING_UNARCHIVED, meetingId);
        }
        return toResponse(meeting, userId);
    }

    /** Deletes the meeting for good. Database rows go by cascade, files once the deletion is final. */
    public void delete(UUID meetingId, UUID userId) {
        meetings.delete(access.require(meetingId, userId, AccessLevel.OWNER));
        audit.record(userId, AuditAction.MEETING_DELETED, meetingId);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storage.deleteMeeting(meetingId);
            }
        });
    }

    private static void apply(Meeting meeting, MeetingRequest request) {
        String description = request.description() == null || request.description().isBlank()
                ? null : request.description().strip();
        meeting.describe(request.title().strip(), description, request.meetingDate());
    }

    private MeetingResponse toResponse(Meeting m, UUID userId) {
        return new MeetingResponse(m.getId(), m.getTitle(), m.getDescription(), m.getMeetingDate(),
                m.isArchived(), m.getOwner().getDisplayName(), access.levelOf(m, userId),
                participants.findByMeetingIdOrderByCreatedAt(m.getId()).stream()
                        .map(ParticipantResponse::from).toList());
    }
}
