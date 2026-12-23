package com.nibe.meeting.insight;

import com.nibe.meeting.common.CurrentUserId;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/meetings/{meetingId}/decisions")
public class DecisionController {

    private final DecisionService decisions;

    public DecisionController(DecisionService decisions) {
        this.decisions = decisions;
    }

    @GetMapping
    public List<DecisionResponse> list(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        return decisions.list(meetingId, userId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DecisionResponse create(@PathVariable UUID meetingId, @CurrentUserId UUID userId,
            @Valid @RequestBody DecisionRequest request) {
        return decisions.create(meetingId, userId, request);
    }

    @PutMapping("/{id}")
    public DecisionResponse update(@PathVariable UUID meetingId, @PathVariable UUID id, @CurrentUserId UUID userId,
            @Valid @RequestBody DecisionRequest request) {
        return decisions.update(meetingId, id, userId, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID meetingId, @PathVariable UUID id, @CurrentUserId UUID userId) {
        decisions.delete(meetingId, id, userId);
    }
}
