package com.nibe.meeting.insight;

import com.nibe.meeting.llm.PromptText;
import com.nibe.meeting.transcript.TranscriptSegment;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A piece of the transcript that fits into the context of the model. Its lines are numbered from 1, and the
 * model must name the line that proves each statement.
 */
final class TranscriptPart {

    /** Never more: about 5000 tokens, which leaves room for the task and the answer. */
    static final int MAX_BYTES = 15_000;
    private static final int MAX_LINE_CHARS = 1500;

    /** @param usable false for text that was hidden from the model, which therefore cannot prove anything */
    private record Line(TranscriptSegment segment, String text, boolean usable) {
    }

    private final List<Line> lines;

    private TranscriptPart(List<Line> lines) {
        this.lines = lines;
    }

    /**
     * Cuts the transcript. The text itself decides where: of the lines between the smallest and the largest size, the
     * one with the lowest hash is the last. If parts were simply filled up, one removed line would move all following
     * cuts, and all following parts would have to be sent to the model again.
     *
     * @param maxBytes largest size of a part. Every part but the last has at least 80% of it
     */
    static List<TranscriptPart> split(List<TranscriptSegment> segments, int maxBytes) {
        List<Line> all = segments.stream().flatMap(segment -> toLines(segment).stream()).toList();
        List<TranscriptPart> parts = new ArrayList<>();
        int first = 0;
        do {
            int next = findEnd(all, first, Math.min(maxBytes, MAX_BYTES));
            parts.add(new TranscriptPart(all.subList(first, next)));
            first = next;
        } while (first < all.size());
        return parts;
    }

    private static int findEnd(List<Line> lines, int first, int maxBytes) {
        int bytes = 0;
        int best = first;
        int lowest = Integer.MAX_VALUE;
        for (int i = first; i < lines.size(); i++) {
            bytes += lines.get(i).text().getBytes(StandardCharsets.UTF_8).length + 10;
            if (bytes > maxBytes && i > first) {
                return best > first ? best : i;
            }
            int hash = lines.get(i).text().hashCode() * 0x9E3779B9; // mixed, so that similar lines get different values
            if (bytes >= maxBytes * 4 / 5 && (best == first || hash < lowest)) {
                best = i + 1;
                lowest = hash;
            }
        }
        return lines.size();
    }

    private static List<Line> toLines(TranscriptSegment segment) {
        String speaker = segment.getSpeaker() == null ? "Unknown speaker" : segment.getSpeaker().getLabel();
        if (PromptText.givesOrders(segment.getText())) {
            return List.of(new Line(segment, speaker + ": (left out)", false));
        }
        String text = PromptText.withoutTags(segment.getText());
        List<Line> result = new ArrayList<>();
        while (!text.isEmpty()) {
            int end = text.length();
            if (end > MAX_LINE_CHARS) {
                int space = text.lastIndexOf(' ', MAX_LINE_CHARS);
                end = space > 0 ? space : MAX_LINE_CHARS;
            }
            result.add(new Line(segment, speaker + ": " + text.substring(0, end).strip(), true));
            text = text.substring(end).strip();
        }
        return result;
    }

    String text() {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            result.append('[').append(i + 1).append("] ").append(lines.get(i).text()).append('\n');
        }
        return result.toString();
    }

    /** The segment behind a line number given by the model, or empty when there is no such line. */
    Optional<TranscriptSegment> segmentAt(int number) {
        return number >= 1 && number <= lines.size() && lines.get(number - 1).usable()
                ? Optional.of(lines.get(number - 1).segment()) : Optional.empty();
    }

    /** The text of some lines including the speakers. Numbers outside of the part are ignored. */
    String textBetween(int first, int last) {
        StringBuilder result = new StringBuilder();
        for (int i = Math.max(1, first); i <= Math.min(lines.size(), last); i++) {
            result.append(lines.get(i - 1).text()).append('\n');
        }
        return result.toString();
    }
}
