package com.nibe.meeting.insight;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns English words such as "by Friday" into a date, counted from the day of the meeting. Language models are
 * unreliable at this. Anything unclear gives no date, and the user sees the original words instead.
 */
final class DueDates {

    private static final String MONTH = "(january|february|march|april|may|june|july|august|september|october|november|december)";
    private static final String DAY = "(\\d{1,2})(?:st|nd|rd|th)?";
    private static final Pattern ISO = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Pattern DAY_MONTH = Pattern.compile("\\b" + DAY + "(?: of)? " + MONTH + "(?:,? (\\d{4}))?\\b");
    private static final Pattern MONTH_DAY = Pattern.compile("\\b" + MONTH + " (?:the )?" + DAY + "(?:,? (\\d{4}))?\\b");
    private static final Pattern WEEKDAY = Pattern.compile("\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");
    private static final Pattern IN_DAYS = Pattern.compile("\\b(?:in|within) (\\d{1,3}|one|two|three|four) (day|week)s?\\b");
    /** "Next Friday" means different days to different people. */
    private static final Pattern UNCLEAR = Pattern.compile("\\b(next|after|before|around|about|maybe|or|not|last)\\b");

    private DueDates() {
    }

    static LocalDate parse(String words, LocalDate meetingDay) {
        if (words == null) {
            return null;
        }
        String text = words.toLowerCase(Locale.ROOT);
        if (UNCLEAR.matcher(text).find()) {
            return null;
        }
        try {
            return parseClear(text, meetingDay);
        } catch (DateTimeException e) {
            return null; // for example 31 February
        }
    }

    private static LocalDate parseClear(String text, LocalDate meetingDay) {
        Matcher iso = ISO.matcher(text);
        if (iso.find()) {
            return LocalDate.parse(iso.group());
        }
        Matcher dayMonth = DAY_MONTH.matcher(text);
        if (dayMonth.find()) {
            return date(dayMonth.group(1), dayMonth.group(2), dayMonth.group(3), meetingDay);
        }
        Matcher monthDay = MONTH_DAY.matcher(text);
        if (monthDay.find()) {
            return date(monthDay.group(2), monthDay.group(1), monthDay.group(3), meetingDay);
        }
        if (text.contains("end of the month") || text.contains("end of this month")) {
            return meetingDay.with(TemporalAdjusters.lastDayOfMonth());
        }
        if (text.contains("tomorrow")) {
            return text.contains("day after") ? null : meetingDay.plusDays(1);
        }
        if (text.matches(".*\\b(today|tonight|this (morning|afternoon|evening))\\b.*")) {
            return meetingDay;
        }
        Matcher weekday = WEEKDAY.matcher(text);
        if (weekday.find()) {
            return meetingDay.with(TemporalAdjusters.next(DayOfWeek.valueOf(weekday.group(1).toUpperCase(Locale.ROOT))));
        }
        Matcher inDays = IN_DAYS.matcher(text);
        if (inDays.find()) {
            int count = switch (inDays.group(1)) {
                case "one" -> 1;
                case "two" -> 2;
                case "three" -> 3;
                case "four" -> 4;
                default -> Integer.parseInt(inDays.group(1));
            };
            return inDays.group(2).equals("week") ? meetingDay.plusWeeks(count) : meetingDay.plusDays(count);
        }
        return null;
    }

    /** Without a year, it is the first such day that is not before the meeting. */
    private static LocalDate date(String day, String month, String year, LocalDate meetingDay) {
        Month m = Month.valueOf(month.toUpperCase(Locale.ROOT));
        int d = Integer.parseInt(day);
        if (year != null) {
            return LocalDate.of(Integer.parseInt(year), m, d);
        }
        LocalDate date = LocalDate.of(meetingDay.getYear(), m, d);
        return date.isBefore(meetingDay) ? date.plusYears(1) : date;
    }
}
