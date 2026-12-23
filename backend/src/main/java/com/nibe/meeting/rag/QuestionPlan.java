package com.nibe.meeting.rag;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What can be read from a question without a language model: which kind of notes it needs and which meetings it means.
 * The word lists are English. Other languages still work, but only with the search in all meetings.
 *
 * @param taskList      true when the question only asks for a list of tasks, which needs no language model
 * @param myTasks       true when only the tasks of the user are wanted
 * @param openTasksOnly true when finished tasks are not wanted
 * @param from          first meeting date, or null
 * @param to            last meeting date, or null
 * @param newest        only this number of newest meetings, or null for all
 */
record QuestionPlan(Set<Topic> topics, boolean taskList, boolean myTasks, boolean openTasksOnly, LocalDate from, LocalDate to,
        Integer newest) {

    enum Topic {
        TASKS,
        DECISIONS,
        NOTES
    }

    private static final Pattern TASKS = words("tasks?|action items?|to-?dos?|assigned|assignee|responsible|deadlines?|due|"
            + "overdue|pending|next steps?|follow-?ups?|who (will|is|has to|must|should|does)");
    private static final Pattern DECISIONS = words("decisions?|decided?|agreed?|agreements?|approved?|rejected|refused|chosen|chose|choose");
    private static final Pattern NOTES = words("summar\\w+|overview|discuss\\w*|talk(ed)? about|topics?|issues?|problems?|"
            + "challenges?|risks?|blockers?|open questions?|key points?|highlights?|takeaways?|updates?|next steps?|happened|compare");
    private static final Pattern OPEN = words("pending|open|outstanding|unfinished|overdue|still");

    private static final Pattern ME = words("i|me|my|mine");
    private static final Pattern TASK_NOUNS = words("tasks?|action items?|to-?dos?");
    /** A question that has no other words has no subject, such as "the payment module", to search for. */
    private static final Pattern LIST_WORDS = words("tasks?|action items?|to-?dos?|pending|open|outstanding|unfinished|still|all|"
            + "current|what|which|list|show|give|tell|please|are|were|is|was|the|a|an|i|me|my|mine|we|our|us|do|does|did|have|has|had|"
            + "there|any|from|in|of|for|to|and|assigned|meetings?|this");

    private static final List<String> NUMBERS = List.of("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten");
    private static final String NUMBER = "(\\d{1,2}|" + String.join("|", NUMBERS) + ")";
    private static final Pattern LAST_MEETINGS = words("(?:last|latest|previous|past|recent) " + NUMBER + " meetings");
    /** Not "the last meeting about the payment module": that one has to be found by its content. */
    private static final Pattern LAST_MEETING = Pattern.compile(
            "\\b(last|latest|previous|most recent) meeting\\b(?!\\s+(about|on|with|for|where|when|in|that)\\b)");
    private static final Pattern LAST_PERIOD = words("(?:last|past|previous) (?:" + NUMBER + " )?(day|week|month|year)s?");
    private static final Pattern YESTERDAY = words("yesterday");
    /** Only with "meeting", because "due this week" is about the deadline. */
    private static final Pattern THIS_PERIOD = words("(today|this week|this month)['’]?s meetings?|meetings? (today|this week|this month)");

    private static final Pattern FOLLOW_UP = Pattern.compile(
            "^(and|but|so|then|why|what about|how about)\\b|\\b(it|that|they|them|he|she|him|her|those|these)\\b");

    static QuestionPlan of(String question, LocalDate today) {
        String text = question.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        Set<Topic> topics = EnumSet.noneOf(Topic.class);
        if (TASKS.matcher(text).find()) {
            topics.add(Topic.TASKS);
        }
        if (DECISIONS.matcher(text).find()) {
            topics.add(Topic.DECISIONS);
        }
        if (NOTES.matcher(text).find()) {
            topics.add(Topic.NOTES);
        }
        LocalDate from = null;
        LocalDate to = null;
        Integer newest = null;
        Matcher meetings = LAST_MEETINGS.matcher(text);
        Matcher period = LAST_PERIOD.matcher(text);
        Matcher current = THIS_PERIOD.matcher(text);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (meetings.find()) {
            newest = number(meetings.group(1));
        } else if (LAST_MEETING.matcher(text).find()) {
            newest = 1;
        } else if (YESTERDAY.matcher(text).find()) {
            from = to = today.minusDays(1);
        } else if (current.find()) {
            String name = current.group(1) == null ? current.group(2) : current.group(1);
            from = name.equals("today") ? today : name.equals("this week") ? monday : today.withDayOfMonth(1);
            to = today;
        } else if (period.find() && period.group(1) != null) {
            int count = number(period.group(1));
            to = today;
            from = switch (period.group(2)) {
                case "day" -> today.minusDays(count);
                case "week" -> today.minusWeeks(count);
                case "month" -> today.minusMonths(count);
                default -> today.minusYears(count);
            };
        } else if (period.hasMatch()) {
            LocalDate month = today.withDayOfMonth(1);
            LocalDate year = today.withDayOfYear(1);
            from = switch (period.group(2)) {
                case "day" -> today.minusDays(1);
                case "week" -> monday.minusWeeks(1);
                case "month" -> month.minusMonths(1);
                default -> year.minusYears(1);
            };
            to = switch (period.group(2)) {
                case "day" -> today;
                case "week" -> monday.minusDays(1);
                case "month" -> month.minusDays(1);
                default -> year.minusDays(1);
            };
        }
        boolean tasks = topics.contains(Topic.TASKS);
        String rest = text;
        for (Pattern pattern : List.of(LAST_MEETINGS, LAST_MEETING, LAST_PERIOD, THIS_PERIOD, YESTERDAY, LIST_WORDS)) {
            rest = pattern.matcher(rest).replaceAll(" ");
        }
        boolean taskList = TASK_NOUNS.matcher(text).find() && rest.replaceAll("[^\\p{L}\\p{N}]", "").isEmpty();
        return new QuestionPlan(topics, taskList, tasks && ME.matcher(text).find(), OPEN.matcher(text).find(), from, to, newest);
    }

    /** The same question inside one meeting that the user has already chosen. */
    QuestionPlan withoutMeetings() {
        return new QuestionPlan(topics, taskList, myTasks, openTasksOnly, null, null, null);
    }

    /** True for questions such as "And by when?" that only make sense after another one. */
    static boolean isFollowUp(String question) {
        String text = question.strip().toLowerCase(Locale.ROOT);
        return text.split("\\s+").length <= 3 || FOLLOW_UP.matcher(text).find();
    }

    boolean namesMeetings() {
        return from != null || newest != null;
    }

    boolean isEmpty() {
        return topics.isEmpty() && !namesMeetings();
    }

    private static int number(String text) {
        return Character.isDigit(text.charAt(0)) ? Math.max(1, Integer.parseInt(text)) : NUMBERS.indexOf(text) + 1;
    }

    private static Pattern words(String alternatives) {
        return Pattern.compile("\\b(?:" + alternatives + ")\\b");
    }
}
