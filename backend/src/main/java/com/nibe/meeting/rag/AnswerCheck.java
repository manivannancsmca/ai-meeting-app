package com.nibe.meeting.rag;

import com.nibe.meeting.rag.KnowledgeRepository.ScopeMeeting;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** Keeps only the sentences that the cited lines can support. */
final class AnswerCheck {

    /** The answer in the form that the model must use. */
    record ModelAnswer(Boolean found, List<Sentence> statements) {

        record Sentence(String text, List<Integer> lines) {
        }
    }

    record Checked(String text, List<ContextLine> sources) {
    }

    /** "8,000" and "8.000" are one number. Otherwise an amount of 4,000 would prove that there are 4 people. */
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d{3})+(?!\\d)|\\d+");
    /** Line numbers belong into the "lines" field, but models sometimes also write them into the text. */
    private static final Pattern REFERENCE = Pattern.compile("\\s*[\\[(](lines? )?\\d+(, ?\\d+)*]|\\s*\\(lines? \\d+(, ?\\d+)*\\)");
    private static final List<String> WORDS = List.of("zero", "one", "two", "three", "four", "five", "six", "seven", "eight",
            "nine", "ten", "eleven", "twelve");
    /** "One" is left out, because it is often not a number: "this one", "one of them". */
    private static final int FIRST_CHECKED_WORD = 2;

    /** The model writes this when it estimates: "There are at least 4 people." */
    private static final Pattern ESTIMATE = Pattern.compile("\\b(at least|at most|mindestens|höchstens)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private AnswerCheck() {
    }

    static List<Checked> check(ModelAnswer answer, AnswerContext context, String question) {
        List<Checked> result = new ArrayList<>();
        if (!Boolean.TRUE.equals(answer.found()) || answer.statements() == null) {
            return result;
        }
        Set<String> known = new HashSet<>();
        for (ModelAnswer.Sentence sentence : answer.statements()) {
            if (sentence == null || sentence.text() == null || sentence.lines() == null) {
                continue;
            }
            String text = REFERENCE.matcher(sentence.text()).replaceAll("").strip();
            Set<UUID> segments = new HashSet<>(); // a task and its transcript line are the same source
            List<ContextLine> sources = sentence.lines().stream().filter(Objects::nonNull).distinct()
                    .map(context::lineAt).filter(Objects::nonNull)
                    .filter(line -> line.segmentId() == null || segments.add(line.segmentId())).toList();
            if (!text.isEmpty() && !sources.isEmpty() && numbersAreProven(text, sources, context, question)
                    && known.add(text.toLowerCase(Locale.ROOT))) {
                result.add(new Checked(text, sources));
            }
        }
        return result;
    }

    /** A wrong date or amount does the most harm. Each number must be in a cited line, its meeting or the question. */
    private static boolean numbersAreProven(String text, List<ContextLine> sources, AnswerContext context, String question) {
        StringBuilder proof = new StringBuilder(question);
        for (ContextLine source : sources) {
            ScopeMeeting meeting = context.meetingOf(source);
            proof.append(' ').append(source.prompt()).append(' ').append(meeting.title()).append(' ').append(meeting.dateText());
        }
        if (ESTIMATE.matcher(text).find() && !ESTIMATE.matcher(proof).find()) {
            return false;
        }
        Set<String> proven = numbers(proof.toString());
        List<String> words = words(proof.toString());
        IntStream.range(0, WORDS.size()).filter(i -> words.contains(WORDS.get(i))).mapToObj(String::valueOf).forEach(proven::add);
        // "There are 3 open tasks" with three tasks as sources. Lines of a conversation cannot be counted like that:
        // four cited lines do not prove that there are four people.
        if (sources.stream().allMatch(source -> source.position() == null)) {
            proven.add(String.valueOf(sources.size()));
        }
        Set<String> claimed = numbers(text);
        words(text).stream().map(WORDS::indexOf).filter(i -> i >= FIRST_CHECKED_WORD).map(String::valueOf).forEach(claimed::add);
        return proven.containsAll(claimed);
    }

    /** "05" and "5" are the same number. */
    private static Set<String> numbers(String text) {
        Set<String> result = new HashSet<>();
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            result.add(matcher.group().replaceAll("[.,]", "").replaceFirst("^0+(?=\\d)", ""));
        }
        return result;
    }

    private static List<String> words(String text) {
        return List.of(text.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"));
    }
}
