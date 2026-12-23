package com.nibe.meeting.transcript;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Compares two versions of a transcript line by line (Myers' algorithm, as used by Git). */
final class TranscriptDiff {

    enum Change {
        ADDED,
        REMOVED,
        /** The same text, but said by somebody else. */
        SPEAKER
    }

    /**
     * @param change     null when the line stayed the same
     * @param oldSpeaker only for a changed speaker; null means unknown
     */
    record Line(ParsedSegment segment, Change change, String oldSpeaker) {
    }

    /** With more differences than this, the texts have little in common and all lines count as replaced. */
    static final int MAX_DIFFERENCES = 2000;

    private TranscriptDiff() {
    }

    static List<Line> compare(List<ParsedSegment> before, List<ParsedSegment> after) {
        List<int[]> steps = findSteps(before, after);
        List<Line> result = new ArrayList<>();
        if (steps == null) {
            before.forEach(line -> result.add(new Line(line, Change.REMOVED, null)));
            after.forEach(line -> result.add(new Line(line, Change.ADDED, null)));
            return result;
        }
        // Walk back from the end to the start.
        int x = before.size();
        int y = after.size();
        for (int d = steps.size() - 1; d >= 0; d--) {
            int k = x - y;
            boolean added = d > 0 && isAdded(steps.get(d - 1), d, k);
            int previousX = d == 0 ? 0 : added ? at(steps.get(d - 1), d - 1, k + 1) : at(steps.get(d - 1), d - 1, k - 1) + 1;
            while (x > previousX && y > 0) {
                result.add(same(before.get(--x), after.get(--y)));
            }
            if (d > 0) {
                result.add(added ? new Line(after.get(--y), Change.ADDED, null) : new Line(before.get(--x), Change.REMOVED, null));
            }
        }
        Collections.reverse(result);
        return result;
    }

    /** For each number of differences d: how far each diagonal k gets in the old text. Null when there are too many. */
    private static List<int[]> findSteps(List<ParsedSegment> before, List<ParsedSegment> after) {
        List<int[]> steps = new ArrayList<>();
        for (int d = 0; d <= MAX_DIFFERENCES; d++) {
            int[] reached = new int[d + 1]; // the diagonals -d, -d+2, ..., d
            for (int k = -d; k <= d; k += 2) {
                int x = 0;
                if (d > 0) {
                    int[] previous = steps.get(d - 1);
                    x = isAdded(previous, d, k) ? at(previous, d - 1, k + 1) : at(previous, d - 1, k - 1) + 1;
                }
                while (x < before.size() && x - k < after.size() && before.get(x).text().equals(after.get(x - k).text())) {
                    x++;
                }
                reached[(k + d) / 2] = x;
                if (x >= before.size() && x - k >= after.size()) {
                    steps.add(reached);
                    return steps;
                }
            }
            steps.add(reached);
        }
        return null;
    }

    private static boolean isAdded(int[] previous, int d, int k) {
        return k == -d || k != d && at(previous, d - 1, k - 1) < at(previous, d - 1, k + 1);
    }

    private static int at(int[] reached, int d, int k) {
        return reached[(k + d) / 2];
    }

    private static Line same(ParsedSegment before, ParsedSegment after) {
        return Objects.equals(before.speaker(), after.speaker())
                ? new Line(after, null, null) : new Line(after, Change.SPEAKER, before.speaker());
    }
}
