package com.nibe.meeting.insight;

import static org.assertj.core.api.Assertions.assertThat;

import com.nibe.meeting.transcript.ParsedSegment;
import com.nibe.meeting.transcript.TranscriptSegment;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TranscriptPartTest {

    @Test
    void partsAreNeitherTooLargeNorLoseLines() {
        List<String> lines = randomLines(1000);
        List<TranscriptPart> parts = split(lines);
        assertThat(parts).hasSizeGreaterThan(3)
                .allMatch(part -> part.text().getBytes(StandardCharsets.UTF_8).length <= TranscriptPart.MAX_BYTES);
        assertThat(parts.stream().mapToLong(part -> part.text().lines().count()).sum()).isEqualTo(1000);
        assertThat(split(List.of("Hello"))).hasSize(1);
        assertThat(split(List.of("word ".repeat(10_000))).size()).isGreaterThan(3);
    }

    @Test
    void aSmallCorrectionLeavesMostPartsUnchanged() {
        List<String> lines = randomLines(1000);
        Set<String> before = new HashSet<>(split(lines).stream().map(TranscriptPart::text).toList());
        int changed = 0;
        for (int i = 0; i < 20; i++) {
            List<String> corrected = new ArrayList<>(lines);
            corrected.remove(i * 50);
            changed += (int) split(corrected).stream().filter(part -> !before.contains(part.text())).count();
        }
        assertThat(changed).as("changed parts in 20 corrections").isBetween(20, 30);
    }

    private static List<String> randomLines(int count) {
        Random random = new Random(3);
        List<String> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            result.add("Line " + random.nextInt(1_000_000) + " word".repeat(1 + random.nextInt(25)));
        }
        return result;
    }

    private static List<TranscriptPart> split(List<String> texts) {
        return TranscriptPart.split(texts.stream()
                .map(text -> new TranscriptSegment(null, null, 0, new ParsedSegment(null, null, null, text))).toList(), TranscriptPart.MAX_BYTES);
    }
}
