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
@RequestMapping("/api/v1/meetings/{meetingId}/action-items")
public class ActionItemController {

    private final ActionItemService items;

    public ActionItemController(ActionItemService items) {
        this.items = items;
    }

    @GetMapping
    public List<ActionItemResponse> list(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        return items.list(meetingId, userId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ActionItemResponse create(@PathVariable UUID meetingId, @CurrentUserId UUID userId,
            @Valid @RequestBody ActionItemRequest request) {
        return items.create(meetingId, userId, request);
    }

    @PutMapping("/{id}")
    public ActionItemResponse update(@PathVariable UUID meetingId, @PathVariable UUID id, @CurrentUserId UUID userId,
            @Valid @RequestBody ActionItemRequest request) {
        return items.update(meetingId, id, userId, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID meetingId, @PathVariable UUID id, @CurrentUserId UUID userId) {
        items.delete(meetingId, id, userId);
    }

    @GetMapping("/{id}/history")
    public List<ActionItemChangeResponse> history(@PathVariable UUID meetingId, @PathVariable UUID id,
            @CurrentUserId UUID userId) {
        return items.history(meetingId, id, userId);
    }
}
