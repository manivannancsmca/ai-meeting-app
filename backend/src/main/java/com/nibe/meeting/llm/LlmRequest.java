package com.nibe.meeting.llm;

import java.util.Collection;
import java.util.UUID;

/**
 * @param userId     the person who caused this request. Its tokens count for their budget
 * @param meetingId  the meeting it is about, or null
 * @param names      people who may appear in the text. They are hidden from models outside of this computer
 * @param jsonSchema the form that the answer must have
 */
public record LlmRequest(LlmTask task, UUID userId, UUID meetingId, Collection<String> names, String system, String user,
        String jsonSchema) {
}
