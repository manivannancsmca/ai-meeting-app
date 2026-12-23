package com.nibe.meeting.rag;

import com.nibe.meeting.llm.PromptText;
import com.nibe.meeting.rag.KnowledgeRepository.ScopeMeeting;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Collects the lines for the model until its share of the context is used up, and gives them numbers from 1. */
final class AnswerContext {

    /** Keeps the prompt near 2000 tokens. More would fit, but reading takes a minute without a graphics card. */
    static final int MAX_BYTES = 6000;
    /** Notes must leave room for the transcript, which is the better proof. */
    static final int MAX_NOTES_BYTES = 3000;
    private static final int MAX_LINE_CHARS = 1500;

    private final Map<UUID, ScopeMeeting> meetings = new LinkedHashMap<>();
    private final List<ContextLine> notes = new ArrayList<>();
    private final List<ContextLine> transcript = new ArrayList<>();
    private final Set<UUID> knownSegments = new HashSet<>();
    private final List<ContextLine> numbered = new ArrayList<>();
    private int bytes;

    AnswerContext(List<ScopeMeeting> newestFirst) {
        newestFirst.forEach(meeting -> meetings.put(meeting.id(), meeting));
    }

    void addNotes(List<ContextLine> lines) {
        for (ContextLine line : lines) {
            if (isUsable(line) && bytes + size(line) <= MAX_NOTES_BYTES) {
                bytes += size(line);
                notes.add(line);
            }
        }
    }

    /** Adds a group of neighbouring lines. Lines that are already there are not repeated. */
    void addTranscript(List<ContextLine> lines) {
        List<ContextLine> added = lines.stream().filter(this::isUsable).filter(line -> !knownSegments.contains(line.segmentId())).toList();
        int size = added.stream().mapToInt(AnswerContext::size).sum();
        // The best group is always used, even if one speaker talked for very long.
        if (bytes + size <= MAX_BYTES || transcript.isEmpty()) {
            bytes += size;
            transcript.addAll(added);
            added.forEach(line -> knownSegments.add(line.segmentId()));
        }
    }

    boolean isEmpty() {
        return notes.isEmpty() && transcript.isEmpty();
    }

    /** The text for the model: newest meeting first, and inside a meeting in the order of the conversation. */
    String text() {
        numbered.clear();
        StringBuilder result = new StringBuilder();
        for (ScopeMeeting meeting : meetings.values()) {
            List<ContextLine> lines = new ArrayList<>(notes.stream().filter(l -> l.meetingId().equals(meeting.id())).toList());
            transcript.stream().filter(l -> l.meetingId().equals(meeting.id())).sorted(Comparator.comparing(ContextLine::position)).forEach(lines::add);
            if (!lines.isEmpty()) {
                String title = PromptText.givesOrders(meeting.title()) ? "(left out)" : PromptText.withoutTags(meeting.title());
                result.append("Meeting \"").append(title).append("\" on ").append(meeting.dateText()).append(":\n");
            }
            for (ContextLine line : lines) {
                numbered.add(line);
                result.append('[').append(numbered.size()).append("] ").append(prompt(line)).append('\n');
            }
        }
        return result.toString();
    }

    /** The line behind a number given by the model, or null when there is none. */
    ContextLine lineAt(int number) {
        return number >= 1 && number <= numbered.size() ? numbered.get(number - 1) : null;
    }

    ScopeMeeting meetingOf(ContextLine line) {
        return meetings.get(line.meetingId());
    }

    private boolean isUsable(ContextLine line) {
        return !PromptText.givesOrders(line.prompt());
    }

    private static String prompt(ContextLine line) {
        String text = PromptText.oneLine(line.prompt());
        return text.length() <= MAX_LINE_CHARS ? text : text.substring(0, MAX_LINE_CHARS) + "…";
    }

    private static int size(ContextLine line) {
        return prompt(line).getBytes(StandardCharsets.UTF_8).length + 6;
    }
}
