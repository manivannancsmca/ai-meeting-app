package com.nibe.meeting.llm;

/** @param model name of the model that answered */
public record LlmAnswer<T>(T value, String model) {
}
