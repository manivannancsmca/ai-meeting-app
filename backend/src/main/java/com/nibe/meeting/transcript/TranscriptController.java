package com.nibe.meeting.transcript;

import com.nibe.meeting.common.CurrentUserId;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TranscriptController {

    private final TranscriptService transcripts;

    public TranscriptController(TranscriptService transcripts) {
        this.transcripts = transcripts;
    }

    /** Answers 204 (no content) while the meeting has no transcript. */
    @GetMapping("/api/v1/meetings/{meetingId}/transcript")
    public ResponseEntity<TranscriptResponse> get(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        return transcripts.getCurrent(meetingId, userId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Saves corrections as a new version. */
    @PatchMapping("/api/v1/meetings/{meetingId}/transcript")
    public TranscriptResponse edit(@PathVariable UUID meetingId, @CurrentUserId UUID userId,
            @Valid @RequestBody TranscriptEditRequest request) {
        return transcripts.edit(meetingId, userId, request);
    }

    @GetMapping("/api/v1/meetings/{meetingId}/transcript/versions")
    public List<TranscriptVersionInfo> history(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        return transcripts.getHistory(meetingId, userId);
    }

    /** One version, compared with the version before it. */
    @GetMapping("/api/v1/meetings/{meetingId}/transcript/versions/{versionNumber}")
    public TranscriptChanges changes(@PathVariable UUID meetingId, @PathVariable int versionNumber,
            @CurrentUserId UUID userId) {
        return transcripts.getChanges(meetingId, userId, versionNumber);
    }

    /** Makes an earlier version the current one again, by adding a copy of it as the newest version. */
    @PostMapping("/api/v1/meetings/{meetingId}/transcript/versions/{versionNumber}/restore")
    public TranscriptResponse restore(@PathVariable UUID meetingId, @PathVariable int versionNumber,
            @CurrentUserId UUID userId) {
        return transcripts.restore(meetingId, userId, versionNumber);
    }
}
