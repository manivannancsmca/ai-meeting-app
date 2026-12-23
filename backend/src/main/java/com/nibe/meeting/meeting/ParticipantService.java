package com.nibe.meeting.meeting;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.meeting.dto.ParticipantRequest;
import com.nibe.meeting.meeting.dto.ParticipantResponse;
import com.nibe.meeting.user.User;
import com.nibe.meeting.user.UserRepository;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Participants and sharing. Only the owner may change them. */
@Service
@Transactional
public class ParticipantService {

    private final ParticipantRepository participants;
    private final MeetingAccess access;
    private final UserRepository users;
    private final AuditService audit;

    public ParticipantService(ParticipantRepository participants, MeetingAccess access, UserRepository users,
            AuditService audit) {
        this.participants = participants;
        this.access = access;
        this.users = users;
        this.audit = audit;
    }

    public ParticipantResponse add(UUID meetingId, UUID ownerId, ParticipantRequest request) {
        Meeting meeting = access.require(meetingId, ownerId, AccessLevel.OWNER);
        rejectOwnerLevel(request.access());

        User user = null;
        if (hasText(request.email())) {
            user = users.findByEmail(request.email().strip().toLowerCase(Locale.ROOT)).orElseThrow(() ->
                    new ApiException(HttpStatus.BAD_REQUEST, "There is no account with this email. "
                            + "Leave the email empty to add the person by name only."));
            if (participants.findByMeetingIdAndUserId(meetingId, user.getId()).isPresent()) {
                throw new ApiException(HttpStatus.CONFLICT, "This person is already a participant.");
            }
        } else if (!hasText(request.displayName())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Enter a name or an email.");
        } else if (request.access() != AccessLevel.NONE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Access can only be given to someone with an account.");
        }

        String name = hasText(request.displayName()) ? request.displayName().strip() : user.getDisplayName();
        Participant participant = participants.save(new Participant(meeting, user, name, request.access()));
        audit.record(ownerId, AuditAction.MEETING_ACCESS_CHANGED, meetingId);
        return ParticipantResponse.from(participant);
    }

    public ParticipantResponse changeAccess(UUID meetingId, UUID participantId, UUID ownerId, AccessLevel level) {
        Participant participant = find(meetingId, participantId, ownerId);
        rejectOwnerLevel(level);
        if (participant.getUser() == null && level != AccessLevel.NONE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Access can only be given to someone with an account.");
        }
        participant.setAccess(level);
        audit.record(ownerId, AuditAction.MEETING_ACCESS_CHANGED, meetingId);
        return ParticipantResponse.from(participant);
    }

    public void remove(UUID meetingId, UUID participantId, UUID ownerId) {
        participants.delete(find(meetingId, participantId, ownerId));
        audit.record(ownerId, AuditAction.MEETING_ACCESS_CHANGED, meetingId);
    }

    private Participant find(UUID meetingId, UUID participantId, UUID ownerId) {
        access.require(meetingId, ownerId, AccessLevel.OWNER);
        return participants.findByIdAndMeetingId(participantId, meetingId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "This participant was not found."));
    }

    private static void rejectOwnerLevel(AccessLevel level) {
        if (level == AccessLevel.OWNER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A meeting has exactly one owner.");
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
