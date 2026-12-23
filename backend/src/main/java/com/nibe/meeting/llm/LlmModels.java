package com.nibe.meeting.llm;

import java.util.List;
import java.util.Optional;

/** All models that are switched on. */
public record LlmModels(List<LlmModel> all) {

    public Optional<LlmModel> find(String id) {
        return all.stream().filter(model -> model.id().equals(id)).findFirst();
    }
}
