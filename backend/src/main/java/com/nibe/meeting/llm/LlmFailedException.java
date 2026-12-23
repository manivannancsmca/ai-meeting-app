package com.nibe.meeting.llm;

/** The models were reached but gave no usable answer. The message is safe to show to users. */
public class LlmFailedException extends RuntimeException {

    public LlmFailedException(String message) {
        super(message);
    }
}
