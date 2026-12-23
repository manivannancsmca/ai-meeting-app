package com.nibe.meeting.rag;

import com.nibe.meeting.llm.PromptText;
import com.nibe.meeting.transcript.TranscriptSegment;
import java.util.ArrayList;
import java.util.List;

/** Cuts a transcript into small groups of lines. In a test, small groups were found more reliably than large ones. */
final class TranscriptChunker {

    static final int MAX_CHARS = 900;

    /** @param firstLine position of the first segment; the last one is included */
    record Chunk(int firstLine, int lastLine, String text) {
    }

    private TranscriptChunker() {
    }

    /** Neighbours share one line, so that a question and its answer are not torn apart. */
    static List<Chunk> split(List<TranscriptSegment> segments) {
        List<String> lines = segments.stream().map(TranscriptChunker::toLine).toList();
        List<Chunk> chunks = new ArrayList<>();
        int first = 0;
        int last = 0;
        while (last < lines.size()) {
            int length = 0;
            last = first;
            while (last < lines.size() && (last <= first + 1 || length + lines.get(last).length() <= MAX_CHARS)) {
                length += lines.get(last++).length();
            }
            chunks.add(new Chunk(first, last - 1, String.join("\n", lines.subList(first, last))));
            first = last - 1;
        }
        return chunks;
    }

    private static String toLine(TranscriptSegment segment) {
        String text = PromptText.givesOrders(segment.getText()) ? "" : segment.getText();
        return segment.getSpeaker() == null ? text : segment.getSpeaker().getLabel() + ": " + text;
    }
}
