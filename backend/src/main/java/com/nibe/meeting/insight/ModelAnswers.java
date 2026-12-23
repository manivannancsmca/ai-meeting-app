package com.nibe.meeting.insight;

import java.util.List;

/** What the language model returns. Nothing in here is trusted before InsightGenerator has checked it. */
final class ModelAnswers {

    record Entry(int line, String text) {
    }

    record Notes(List<Entry> topics, List<Entry> points, List<Entry> questions, List<Entry> risks, List<Entry> nextSteps) {
    }

    record ActionItems(List<Item> actionItems) {

        record Item(int line, String title, String description, String assignee, String due, Priority priority) {
        }
    }

    record Decisions(List<Item> decisions) {

        record Item(int line, String title, String description, DecisionType type, String owner, DecisionCategory category) {
        }
    }

    record Overview(String objective, String overview) {
    }

    private ModelAnswers() {
    }
}
