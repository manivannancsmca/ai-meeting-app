package com.nibe.meeting.llm;

/** What a language model is asked to do. The configuration decides which models are used for each task. */
public enum LlmTask {
    MEETING_NOTES,
    ACTION_ITEMS,
    DECISIONS,
    OVERVIEW,
    ANSWER
}
