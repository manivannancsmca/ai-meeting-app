package com.nibe.meeting.llm;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces personal data by words such as PERSON_1 before a text leaves this computer, and puts the real values back
 * into the answer. The same value always gets the same word, so the model still understands who does what.
 *
 * <p>It finds email addresses, long numbers such as phone and account numbers, and the names it is given. It cannot
 * find names that nobody entered, postal addresses, or what somebody says about a person.
 */
final class PersonalData {

    static final String EXPLANATION = "Words such as PERSON_1, SURNAME_1, EMAIL_1, ACCOUNT_1 or NUMBER_1 stand for real values. "
            + "Copy them exactly when you need them.";

    private static final Pattern EMAIL = Pattern.compile("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)+");
    private static final Pattern ACCOUNT = Pattern.compile("\\b[A-Z]{2}\\d{2}(?: ?[A-Z\\d]{4}){2,7}(?: ?[A-Z\\d]{1,3})?\\b"); // IBAN
    /** Dates are needed for deadlines and are no personal data. */
    private static final Pattern DATE = Pattern.compile("(?<!\\d)((19|20)\\d{2}[-./]\\d{1,2}[-./]\\d{1,2}|\\d{1,2}[-./]\\d{1,2}[-./](19|20)\\d{2})(?!\\d)");
    private static final Pattern DIGITS = Pattern.compile("(?<![\\p{L}\\p{N}_€$£])[+(]{0,2}\\d[\\d ()/.-]{5,}\\d(?![\\p{L}\\p{N}_])");
    private static final Pattern TWO_BLOCKS = Pattern.compile("(?!19|20)\\d{4}[ -]\\d{4}");
    private static final Pattern WORD = Pattern.compile("(?<![\\p{L}\\p{M}_])\\p{L}[\\p{L}\\p{M}]*+(?!_)");
    private static final Pattern PLACEHOLDER = Pattern.compile("(?<![\\p{L}\\p{N}])(PERSON|SURNAME|EMAIL|ACCOUNT|NUMBER)_\\d+", Pattern.CASE_INSENSITIVE);
    /** Parts of labels such as "Speaker 1" that are not names. */
    private static final Set<String> NO_NAMES = Set.of("speaker", "unknown", "guest", "user", "participant", "meeting", "room", "team");

    private final Map<String, String> valueOf = new HashMap<>();
    private final Map<String, String> placeholderOf = new HashMap<>();
    private final Map<String, Integer> counts = new HashMap<>();
    /** Lower case. A name in the text must begin with a capital letter, because "will" is mostly not a person. */
    private final Map<String, String> nameWords = new HashMap<>();
    private final String text;

    PersonalData(String original, Collection<String> names) {
        for (String name : names) {
            String kind = "PERSON";
            Matcher words = WORD.matcher(name);
            while (words.find()) {
                String word = words.group();
                if (isNameWord(word)) {
                    String placeholder = nameWords.get(word.toLowerCase(Locale.ROOT));
                    nameWords.put(word.toLowerCase(Locale.ROOT), placeholder == null ? placeholder(kind, word) : placeholder);
                    kind = "SURNAME";
                }
            }
        }
        String result = replace(original, EMAIL, "EMAIL", value -> true);
        result = replace(result, ACCOUNT, "ACCOUNT", value -> true);
        result = betweenDates(result, part -> replace(part, DIGITS, "NUMBER", PersonalData::isPersonalNumber));
        this.text = WORD.matcher(result).replaceAll(word -> Matcher.quoteReplacement(maskName(word)));
    }

    /** The text that may leave this computer. */
    String text() {
        return text;
    }

    /** Puts the real values into an answer. Words that were never given out stay as they are. */
    String restore(String json) {
        return PLACEHOLDER.matcher(json).replaceAll(found ->
                Matcher.quoteReplacement(escape(valueOf.getOrDefault(found.group().toUpperCase(Locale.ROOT), found.group()))));
    }

    private String replace(String input, Pattern pattern, String kind, Predicate<String> isPersonal) {
        return pattern.matcher(input).replaceAll(found -> Matcher.quoteReplacement(
                isPersonal.test(found.group()) ? placeholder(kind, found.group()) : found.group()));
    }

    private String placeholder(String kind, String value) {
        return placeholderOf.computeIfAbsent(kind + " " + value, key -> {
            String placeholder = kind + "_" + counts.merge(kind, 1, Integer::sum);
            valueOf.put(placeholder, value);
            return placeholder;
        });
    }

    private String maskName(MatchResult found) {
        String word = found.group();
        if (!isNameWord(word)) {
            return word;
        }
        String lower = word.toLowerCase(Locale.ROOT);
        String placeholder = nameWords.get(lower);
        if (placeholder == null && lower.endsWith("s") && nameWords.containsKey(lower.substring(0, lower.length() - 1))) {
            return nameWords.get(lower.substring(0, lower.length() - 1)) + word.charAt(word.length() - 1); // German: "Anas Vorschlag"
        }
        return placeholder == null ? word : placeholder;
    }

    private static boolean isNameWord(String word) {
        return word.length() > 1 && !Character.isLowerCase(word.codePointAt(0)) && !NO_NAMES.contains(word.toLowerCase(Locale.ROOT));
    }

    private static String betweenDates(String input, UnaryOperator<String> change) {
        StringBuilder result = new StringBuilder();
        Matcher date = DATE.matcher(input);
        int end = 0;
        while (date.find()) {
            result.append(change.apply(input.substring(end, date.start()))).append(date.group());
            end = date.end();
        }
        return result.append(change.apply(input.substring(end))).toString();
    }

    /** Phone, card and identity numbers. In case of doubt a number is hidden, because the answer gets it back anyway. */
    private static boolean isPersonalNumber(String value) {
        long digits = value.chars().filter(Character::isDigit).count();
        boolean likeAPhoneNumber = "+(0".indexOf(value.charAt(0)) >= 0 || value.length() == digits;
        return digits >= 9 || digits >= 7 && likeAPhoneNumber || TWO_BLOCKS.matcher(value).matches();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
