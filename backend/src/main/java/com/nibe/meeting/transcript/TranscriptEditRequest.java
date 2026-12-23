package com.nibe.meeting.transcript;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Corrections of the current transcript. Lines that are not mentioned stay as they are.
 *
 * @param baseVersion the version the user was looking at
 */
public record TranscriptEditRequest(
        @NotNull Integer baseVersion, @NotEmpty @Size(max = 50_000) List<@NotNull @Valid Edit> edits) {

    /**
     * @param speaker the speaker after the correction; null or empty means unknown
     * @param text    the new text, or null when it did not change
     * @param removed true to leave this line out; may be missing
     */
    public record Edit(
            @NotNull UUID segmentId, @Size(max = 100) String speaker, @Size(max = 20_000) String text, Boolean removed) {
    }
}
