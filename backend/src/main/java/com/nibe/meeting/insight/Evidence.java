package com.nibe.meeting.insight;

import com.nibe.meeting.insight.MeetingNotes.Assignment;
import com.nibe.meeting.insight.MeetingSource.Person;
import com.nibe.meeting.transcript.TranscriptSegment;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Checks claims of the language model against the transcript. When something cannot be proven, the result is the
 * careful one: a user has to confirm it. The word lists are English, so other languages need confirmation more often.
 */
final class Evidence {

    private static final Set<String> PLACEHOLDERS = Set.of("empty", "none", "null", "unknown", "unknown speaker", "n/a",
            "na", "-", "nobody", "no one", "somebody", "someone", "everybody", "everyone", "unassigned",
            "not specified", "not mentioned", "tbd");
    private static final Pattern ACCEPTS = Pattern.compile(
            "\\bI(['’]ll| will| can\\b(?!['’]t)|['’]m going to| am going to| have to| need to)|\\bwill do\\b|\\blet me\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AGREES = Pattern.compile(
            "\\b(agreed?|decided|decision|approved?|confirmed?|settled|go ahead|go with|we will|we['’]ll|we won['’]t|"
                    + "fine with (me|that|us|it)|(then|so|yes,?) (we|let us|let['’]s) do (it|that)|no objections?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern POSTPONES = Pattern.compile(
            "\\b(discuss|talk about|decide|think about|look at) (it|that|this|about it)\\b.{0,30}\\b(in|next|later|tomorrow|on|when)\\b"
                    + "|\\bpostponed?\\b", Pattern.CASE_INSENSITIVE);
    /** Statements about different things in one line: "The budget is 8,000, and the video is postponed." */
    private static final Pattern STATEMENT_END = Pattern.compile("(?<=[.!?;])\\s+|,\\s+|\\s+(?=(and|but)\\s)", Pattern.CASE_INSENSITIVE);
    /** "It is postponed" is about whatever was said before. */
    private static final Pattern POINTS_BACK = Pattern.compile("\\b(it|that|this|these|those|both|everything|all)\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> COMMON_WORDS = Set.of("the", "and", "but", "for", "are", "was", "were", "will", "has", "have", "had",
            "not", "that", "this", "then", "with", "from", "until", "about", "our", "his", "her", "its", "their", "should", "would", "can",
            "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december");
    private static final Pattern CLAIMS_DECISION = Pattern.compile("\\b(decided|agreed|approved)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DENIES = Pattern.compile("\\b(not|no|nothing|never|without)\\b|n['’]t\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+");
    /** An agreement often follows the proposal by a few lines. */
    private static final int LINES_UNTIL_AGREEMENT = 3;

    private Evidence() {
    }

    /** Removes values such as "none" that models write instead of leaving a field empty. */
    static String clean(String value) {
        if (value == null || value.isBlank() || PLACEHOLDERS.contains(value.strip().toLowerCase(Locale.ROOT))) {
            return null;
        }
        return value.strip();
    }

    /** Without a proven decision in the notes, the overview must not claim one. Such sentences are removed. */
    static String overview(String value, List<DecisionType> decisions) {
        String text = clean(value);
        if (text == null || decisions.contains(DecisionType.CONFIRMED) || decisions.contains(DecisionType.REJECTED)) {
            return text;
        }
        return clean(SENTENCE_END.splitAsStream(text)
                .filter(sentence -> !CLAIMS_DECISION.matcher(sentence).find() || DENIES.matcher(sentence).find())
                .collect(Collectors.joining(" ")));
    }

    /** Accepts a name without question only if the person is known and the cited line shows that they do the work. */
    static Assignment assignment(String claimed, TranscriptPart part, TranscriptSegment segment, List<Person> people) {
        String name = clean(claimed);
        if (name == null || name.length() > 100) {
            return new Assignment(null, null, false);
        }
        Optional<Person> person = find(name, people);
        if (person.isEmpty() && !mentions(part.text(), name)) {
            return new Assignment(null, null, false); // the model made it up
        }
        boolean accepts = segment.getSpeaker() != null && samePerson(segment.getSpeaker().getLabel(), name)
                && ACCEPTS.matcher(segment.getText()).find();
        boolean proven = accepts || mentions(segment.getText(), name);
        return person.map(p -> new Assignment(p.name(), p.participantId(), !proven))
                .orElseGet(() -> new Assignment(name, null, true));
    }

    /** The name if it belongs to the meeting, otherwise null. */
    static String knownName(String claimed, TranscriptPart part, List<Person> people) {
        String name = clean(claimed);
        if (name == null || name.length() > 100) {
            return null;
        }
        return find(name, people).map(Person::name).orElse(mentions(part.text(), name) ? name : null);
    }

    /** A decision only counts as confirmed when words of agreement are close to it. */
    static DecisionType decisionType(DecisionType claimed, String title, TranscriptPart part, int line) {
        if (claimed == null) {
            return DecisionType.PROPOSED;
        }
        if (claimed != DecisionType.REJECTED && isPostponed(title, part.textBetween(line, line))) {
            return DecisionType.OPEN;
        }
        boolean agreed = AGREES.matcher(part.textBetween(line, line + LINES_UNTIL_AGREEMENT)).find();
        return claimed == DecisionType.CONFIRMED && !agreed ? DecisionType.PROPOSED : claimed;
    }

    /**
     * If only a part of the line postpones something, it counts only for a decision about the same thing. When the title
     * belongs to no part of the line, the careful answer is yes.
     */
    private static boolean isPostponed(String title, String line) {
        if (!POSTPONES.matcher(line).find()) {
            return false;
        }
        Set<String> subject = contentWords(title);
        boolean settledElsewhere = false;
        for (String statement : STATEMENT_END.split(line)) {
            if (!Collections.disjoint(subject, contentWords(statement))) {
                if (POSTPONES.matcher(statement).find()) {
                    return true;
                }
                settledElsewhere = true;
            }
        }
        // "The budget, let us discuss it next week" was cut in the middle, so "it" can be the budget.
        return !settledElsewhere || STATEMENT_END.splitAsStream(line).noneMatch(s -> POSTPONES.matcher(s).find())
                || STATEMENT_END.splitAsStream(line).anyMatch(s -> POSTPONES.matcher(s).find() && POINTS_BACK.matcher(s).find());
    }

    private static Set<String> contentWords(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(word -> word.length() > 2 && !COMMON_WORDS.contains(word)).collect(Collectors.toSet());
    }

    /** The words that state a deadline, or null when they are not in the transcript near the cited line. */
    static String dueText(String claimed, TranscriptPart part, int line) {
        String text = clean(claimed);
        if (text == null || text.length() > 200) {
            return null;
        }
        String near = part.textBetween(line - 1, line + 1).toLowerCase(Locale.ROOT);
        return near.contains(text.toLowerCase(Locale.ROOT)) ? text : null;
    }

    /** "Grace will write the agreement" is a task for Grace, not a proposal to the group. */
    static boolean isAboutOnePerson(String title, List<Person> people) {
        String[] words = title.strip().split("\\s+", 2);
        return words.length == 2 && people.stream().anyMatch(p -> p.name().split("\\s+")[0].equalsIgnoreCase(words[0]));
    }

    /** Finds a person by full name, or by first name when only one person has it. */
    static Optional<Person> find(String name, List<Person> people) {
        Optional<Person> exact = people.stream().filter(p -> p.name().equalsIgnoreCase(name)).findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        List<Person> similar = people.stream().filter(p -> samePerson(p.name(), name)).toList();
        return similar.size() == 1 ? Optional.of(similar.getFirst()) : Optional.empty();
    }

    /** "Ana" and "Ana Silva" may be the same person. "Ana Silva" and "Ana Costa" are not. */
    private static boolean samePerson(String a, String b) {
        String x = a.strip().toLowerCase(Locale.ROOT);
        String y = b.strip().toLowerCase(Locale.ROOT);
        return x.equals(y) || x.startsWith(y + " ") || y.startsWith(x + " ");
    }

    private static boolean mentions(String text, String name) {
        String firstName = name.strip().split("\\s+")[0];
        return Pattern.compile("(?<!\\p{L})" + Pattern.quote(firstName) + "(?!\\p{L})",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text).find();
    }
}
