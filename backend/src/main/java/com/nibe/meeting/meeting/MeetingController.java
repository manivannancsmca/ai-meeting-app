package com.nibe.meeting.meeting;

import com.nibe.meeting.common.CurrentUserId;
import com.nibe.meeting.common.PageResponse;
import com.nibe.meeting.meeting.dto.AccessRequest;
import com.nibe.meeting.meeting.dto.MeetingListItem;
import com.nibe.meeting.meeting.dto.MeetingRequest;
import com.nibe.meeting.meeting.dto.MeetingResponse;
import com.nibe.meeting.meeting.dto.ParticipantRequest;
import com.nibe.meeting.meeting.dto.ParticipantResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/meetings")
public class MeetingController {

    private final MeetingService meetings;
    private final ParticipantService participants;

    public MeetingController(MeetingService meetings, ParticipantService participants) {
        this.meetings = meetings;
        this.participants = participants;
    }

    @GetMapping
    public PageResponse<MeetingListItem> list(@CurrentUserId UUID userId,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "false") boolean archived,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return meetings.list(userId, search, archived, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingResponse create(@CurrentUserId UUID userId, @Valid @RequestBody MeetingRequest request) {
        return meetings.create(userId, request);
    }

    @GetMapping("/{id}")
    public MeetingResponse get(@PathVariable UUID id, @CurrentUserId UUID userId) {
        return meetings.get(id, userId);
    }

    @PutMapping("/{id}")
    public MeetingResponse update(@PathVariable UUID id, @CurrentUserId UUID userId,
            @Valid @RequestBody MeetingRequest request) {
        return meetings.update(id, userId, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @CurrentUserId UUID userId) {
        meetings.delete(id, userId);
    }

    /** Hides the meeting from the list and from questions about all meetings. */
    @PutMapping("/{id}/archive")
    public MeetingResponse archive(@PathVariable UUID id, @CurrentUserId UUID userId) {
        return meetings.setArchived(id, userId, true);
    }

    @DeleteMapping("/{id}/archive")
    public MeetingResponse unarchive(@PathVariable UUID id, @CurrentUserId UUID userId) {
        return meetings.setArchived(id, userId, false);
    }

    @PostMapping("/{id}/participants")
    @ResponseStatus(HttpStatus.CREATED)
    public ParticipantResponse addParticipant(@PathVariable UUID id, @CurrentUserId UUID userId,
            @Valid @RequestBody ParticipantRequest request) {
        return participants.add(id, userId, request);
    }

    @PutMapping("/{id}/participants/{participantId}/access")
    public ParticipantResponse changeAccess(@PathVariable UUID id, @PathVariable UUID participantId,
            @CurrentUserId UUID userId, @Valid @RequestBody AccessRequest request) {
        return participants.changeAccess(id, participantId, userId, request.access());
    }

    @DeleteMapping("/{id}/participants/{participantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeParticipant(@PathVariable UUID id, @PathVariable UUID participantId,
            @CurrentUserId UUID userId) {
        participants.remove(id, participantId, userId);
    }
}
