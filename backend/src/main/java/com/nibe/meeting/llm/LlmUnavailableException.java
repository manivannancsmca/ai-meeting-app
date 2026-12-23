package com.nibe.meeting.llm;

/** No model can be reached at the moment. Trying again later can help. */
public class LlmUnavailableException extends RuntimeException {

    public LlmUnavailableException(String message) {
        super(message);
    }
}
