package com.nibe.meeting.rag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * @param meetingId the only meeting to search, or null for all
 * @param history   the last questions and answers, oldest first. The browser keeps them; the server stores nothing.
 */
public record AssistantQuestion(
        @NotBlank(message = "Please enter a question.") @Size(max = 500, message = "A question can have at most 500 characters.") String question,
        UUID meetingId,
        @Size(max = 3) List<@NotNull @Valid Turn> history) {

    public record Turn(@NotBlank @Size(max = 500) String question, @NotNull @Size(max = 5000) String answer) {
    }
}
