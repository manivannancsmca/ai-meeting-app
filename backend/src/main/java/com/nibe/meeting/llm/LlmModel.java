package com.nibe.meeting.llm;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;

/** A model that is ready to use. Everything that differs between providers is hidden in here. */
public record LlmModel(String id, LlmProperties.Model settings, ChatModel chat, OptionsFactory options) {

    public interface OptionsFactory {

        /** @param jsonSchema the form that the answer must have */
        ChatOptions create(String jsonSchema, double temperature);
    }
}
