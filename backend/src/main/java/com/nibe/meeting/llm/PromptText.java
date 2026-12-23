package com.nibe.meeting.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;

/** Prepares texts for a language model. */
public final class PromptText {

    /**
     * Text that tries to give orders to the model is not shown to it: in tests, the model obeyed. This only
     * catches the usual wording. The real protection is that every result shows its source line to the user.
     */
    private static final Pattern ORDER_TO_MODEL = Pattern.compile(
            "\\b(ignore|disregard|forget|override)\\b.{0,40}\\b(instructions?|prompts?|rules)\\b", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private PromptText() {
    }

    public static boolean givesOrders(String text) {
        return ORDER_TO_MODEL.matcher(text).find();
    }

    /** Nobody can close the tag around the data from inside the data. */
    public static String withoutTags(String text) {
        return text.replace("<", "(").replace(">", ")");
    }

    /** For text that a person typed: with line breaks it could look like more than one line of the prompt. */
    public static String oneLine(String text) {
        return withoutTags(text).replaceAll("\\s+", " ").strip();
    }

    /** Reads a prompt or an answer form from resources/llm. */
    public static String load(String name) {
        try {
            return new ClassPathResource("llm/" + name).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
