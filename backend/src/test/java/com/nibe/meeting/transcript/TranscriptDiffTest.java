package com.nibe.meeting.transcript;

import static org.assertj.core.api.Assertions.assertThat;

import com.nibe.meeting.transcript.TranscriptDiff.Change;
import com.nibe.meeting.transcript.TranscriptDiff.Line;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TranscriptDiffTest {

    @Test
    void showsAddedRemovedAndCorrectedLines() {
        assertThat(show(lines("a", "b", "c", "d"), lines("a", "B", "c", "d", "e"))).containsExactly(" a", "-b", "+B", " c", " d", "+e");
        assertThat(show(lines("a", "b"), lines("b"))).containsExactly("-a", " b");
        assertThat(show(lines("a"), lines("b"))).containsExactly("-a", "+b");
        assertThat(show(lines("a", "b"), lines("a", "b"))).containsExactly(" a", " b");
    }

    @Test
    void aNewSpeakerIsNotANewLine() {
        var before = List.of(new ParsedSegment(null, 5L, null, "Hi"));
        var after = List.of(new ParsedSegment("Ana", 5L, null, "Hi"));
        assertThat(TranscriptDiff.compare(before, after)).containsExactly(new Line(after.getFirst(), Change.SPEAKER, null));
        assertThat(TranscriptDiff.compare(after, before)).containsExactly(new Line(before.getFirst(), Change.SPEAKER, "Ana"));
    }

    @Test
    void bothVersionsCanAlwaysBeReadFromTheResult() {
        Random random = new Random(7);
        for (int run = 0; run < 2000; run++) {
            List<ParsedSegment> before = randomLines(random);
            List<ParsedSegment> after = randomLines(random);
            List<Line> result = TranscriptDiff.compare(before, after);
            assertThat(result.stream().filter(line -> line.change() != Change.ADDED).map(Line::segment)).isEqualTo(before);
            assertThat(result.stream().filter(line -> line.change() != Change.REMOVED).map(Line::segment)).isEqualTo(after);
        }
    }

    @Test
    void completelyDifferentLongTextsAreReplaced() {
        List<ParsedSegment> before = IntStream.range(0, 5000).mapToObj(i -> line("old " + i)).toList();
        List<ParsedSegment> after = IntStream.range(0, 5000).mapToObj(i -> line("new " + i)).toList();
        assertThat(TranscriptDiff.compare(before, after)).hasSize(10_000);
    }

    private static List<String> show(List<ParsedSegment> before, List<ParsedSegment> after) {
        return TranscriptDiff.compare(before, after).stream()
                .map(line -> (line.change() == null ? " " : line.change() == Change.ADDED ? "+" : "-") + line.segment().text()).toList();
    }

    private static List<ParsedSegment> randomLines(Random random) {
        List<ParsedSegment> result = new ArrayList<>();
        for (int i = random.nextInt(12); i > 0; i--) {
            result.add(line(String.valueOf((char) ('a' + random.nextInt(4)))));
        }
        return result;
    }

    private static List<ParsedSegment> lines(String... texts) {
        return List.of(texts).stream().map(TranscriptDiffTest::line).toList();
    }

    private static ParsedSegment line(String text) {
        return new ParsedSegment(null, null, null, text);
    }
}
