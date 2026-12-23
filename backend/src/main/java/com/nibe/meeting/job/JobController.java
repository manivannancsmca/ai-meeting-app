package com.nibe.meeting.job;

import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.common.CurrentUserId;
import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.MeetingAccess;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/jobs")
public class JobController {

    private final JobQueue queue;
    private final MeetingAccess access;

    public JobController(JobQueue queue, MeetingAccess access) {
        this.queue = queue;
        this.access = access;
    }

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void retry(@PathVariable UUID id, @CurrentUserId UUID userId) {
        UUID meetingId = queue.findMeetingId(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "This meeting was not found."));
        access.require(meetingId, userId, AccessLevel.EDITOR);
        if (!queue.restart(id, userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "Only failed processing can be started again.");
        }
    }
}
