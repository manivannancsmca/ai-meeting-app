package com.nibe.meeting.llm;

/** The user has no tokens left for today. The message is safe to show to users. */
public class LlmBudgetException extends RuntimeException {

    public LlmBudgetException(String message) {
        super(message);
    }
}
