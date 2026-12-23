package com.nibe.meeting.transcript;

import com.nibe.meeting.file.FileType;
import com.nibe.meeting.job.JobFailedException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.springframework.stereotype.Component;

/** Turns a transcript file into segments. */
@Component
public class TranscriptParser {

    private static final int MAX_SEGMENTS = 50_000;

    private static final String TIME = "(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{2})(?:[.,](\\d{1,3}))?";
    private static final Pattern CUE_TIMES = Pattern.compile("^\\s*" + TIME + "\\s*-->\\s*" + TIME + ".*$");
    private static final Pattern VTT_VOICE = Pattern.compile("<v(?:\\.[^ >]*)?\\s+([^>]+)>");
    private static final Pattern LINE_TIME = Pattern.compile("^[\\[(]?" + TIME + "[])]?\\s*[-–]?\\s+(?=\\S)");
    /** "Name: words", or the name alone on its line. At most four words, starting with a capital letter or a letter without case. */
    private static final Pattern SPEAKER = Pattern.compile(
            "^((?=[\\p{Lu}\\p{Lo}])[\\p{L}\\p{M}\\p{N}.'’()-]+(?: [\\p{L}\\p{M}\\p{N}.'’()-]+){0,3}):(?=\\s|$)");
    /** Headings that look like a speaker but are not. */
    private static final Set<String> NOT_SPEAKERS = Set.of("note", "notes", "agenda", "action", "actions",
            "action item", "action items", "decision", "decisions", "date", "time", "location", "subject", "topic",
            "title", "summary", "attendees", "participants", "meeting", "next steps", "duration");

    public List<ParsedSegment> parse(FileType type, InputStream content) throws IOException {
        List<ParsedSegment> segments = switch (type) {
            case SRT, VTT -> parseCues(decode(content.readAllBytes()));
            case TXT -> parseText(decode(content.readAllBytes()));
            case PDF -> parseText(readPdf(content));
            case DOCX -> parseText(readDocx(content));
            default -> throw new IllegalArgumentException(type + " is not a transcript");
        };
        if (segments.isEmpty()) {
            throw new JobFailedException("No readable transcript text was found in this file.");
        }
        if (segments.size() > MAX_SEGMENTS) {
            throw new JobFailedException("This transcript is too long.");
        }
        return segments;
    }

    /** SRT and WebVTT: blocks separated by empty lines, each with a time line followed by text. */
    private static List<ParsedSegment> parseCues(String content) {
        List<ParsedSegment> result = new ArrayList<>();
        for (String block : content.split("\n[ \t]*\n")) {
            List<String> lines = block.lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                Matcher times = CUE_TIMES.matcher(lines.get(i));
                if (times.matches()) {
                    String text = String.join(" ", lines.subList(i + 1, lines.size()));
                    Matcher voice = VTT_VOICE.matcher(text);
                    String speaker = voice.find() ? unescape(voice.group(1)).strip() : null;
                    text = unescape(text.replaceAll("</?[a-zA-Z0-9][^>]*>", ""));
                    addSegment(result, speaker, millis(times, 1), millis(times, 5), text);
                    break;
                }
            }
        }
        return result;
    }

    /**
     * Plain text: a line starting with a time or a speaker begins a new segment. Other lines continue the
     * current one until an empty line. Text without a stated speaker stays without one: we do not guess.
     */
    private static List<ParsedSegment> parseText(String content) {
        List<ParsedSegment> result = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        Long start = null;
        for (String raw : content.split("\n", -1)) {
            String line = raw.strip();
            Matcher time = LINE_TIME.matcher(line);
            boolean hasTime = time.find();
            boolean startsNew = line.isEmpty() || hasTime || findSpeaker(line) != null;
            if (startsNew) {
                addSegment(result, null, start, null, text.toString());
                text.setLength(0);
                start = hasTime ? millis(time, 1) : null;
            }
            text.append(hasTime ? line.substring(time.end()) : line).append(' ');
        }
        addSegment(result, null, start, null, text.toString());
        return result;
    }

    private static void addSegment(List<ParsedSegment> result, String speaker, Long start, Long end, String text) {
        String clean = text.replace("\0", "").replaceAll("\\s+", " ").strip();
        if (speaker == null) {
            speaker = findSpeaker(clean);
            if (speaker != null) {
                clean = clean.substring(speaker.length() + 1).strip();
            }
        }
        if (!clean.isEmpty()) {
            String label = speaker == null || speaker.isBlank() ? null : speaker.substring(0, Math.min(100, speaker.length()));
            result.add(new ParsedSegment(label, start, end, clean));
        }
    }

    private static String findSpeaker(String line) {
        Matcher matcher = SPEAKER.matcher(line);
        return matcher.find() && !NOT_SPEAKERS.contains(matcher.group(1).toLowerCase(Locale.ROOT))
                ? matcher.group(1) : null;
    }

    private static Long millis(Matcher m, int group) {
        long hours = m.group(group) == null ? 0 : Long.parseLong(m.group(group));
        long minutes = Long.parseLong(m.group(group + 1));
        long seconds = Long.parseLong(m.group(group + 2));
        String fraction = m.group(group + 3);
        long millis = fraction == null ? 0 : Long.parseLong((fraction + "00").substring(0, 3));
        return ((hours * 60 + minutes) * 60 + seconds) * 1000 + millis;
    }

    private static String unescape(String text) {
        return text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }

    private static String readPdf(InputStream content) throws IOException {
        try (PDDocument document = Loader.loadPDF(content.readAllBytes())) {
            return normalize(new PDFTextStripper().getText(document));
        } catch (InvalidPasswordException e) {
            throw new JobFailedException("This PDF is protected by a password.");
        } catch (IOException e) {
            throw new JobFailedException("This PDF is damaged and cannot be read.");
        }
    }

    private static String readDocx(InputStream content) throws IOException {
        byte[] bytes = content.readAllBytes(); // a read error here is temporary; one below means a bad file
        try (XWPFDocument document = new XWPFDocument(new java.io.ByteArrayInputStream(bytes))) {
            return normalize(document.getBodyElements().stream()
                    .map(TranscriptParser::docxText).collect(Collectors.joining("\n\n")));
        } catch (IOException | RuntimeException e) {
            throw new JobFailedException("This Word document is damaged and cannot be read.");
        }
    }

    private static String docxText(IBodyElement element) {
        return switch (element) {
            case XWPFParagraph paragraph -> paragraph.getText();
            case XWPFTable table -> table.getRows().stream()
                    .map(row -> row.getTableCells().stream().map(cell -> cell.getText().strip())
                            .collect(Collectors.joining(" ")))
                    .collect(Collectors.joining("\n\n"));
            default -> "";
        };
    }

    /** Uses the byte order mark if there is one, then UTF-8, then the older Windows encoding. */
    private static String decode(byte[] bytes) {
        if (bytes.length >= 2 && (bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xFE
                || bytes[0] == (byte) 0xFE && bytes[1] == (byte) 0xFF)) {
            return normalize(new String(bytes, StandardCharsets.UTF_16));
        }
        try {
            return normalize(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException e) {
            return normalize(new String(bytes, Charset.forName("windows-1252")));
        }
    }

    private static String normalize(String text) {
        return text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
    }
}
