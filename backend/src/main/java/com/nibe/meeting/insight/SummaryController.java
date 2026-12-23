package com.nibe.meeting.insight;

import com.nibe.meeting.common.CurrentUserId;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/meetings/{meetingId}/summaries")
public class SummaryController {

    private final SummaryService summaries;

    public SummaryController(SummaryService summaries) {
        this.summaries = summaries;
    }

    @GetMapping
    public List<SummaryInfo> history(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        return summaries.getHistory(meetingId, userId);
    }

    @GetMapping("/current")
    public SummaryState current(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        return summaries.getCurrent(meetingId, userId);
    }

    @GetMapping("/{versionNumber}")
    public SummaryResponse version(@PathVariable UUID meetingId, @PathVariable int versionNumber, @CurrentUserId UUID userId) {
        return summaries.getVersion(meetingId, userId, versionNumber);
    }

    /** Writes a new summary, action items and decisions in the background. Items changed by people are kept. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestNew(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        summaries.requestNew(meetingId, userId);
    }
}
