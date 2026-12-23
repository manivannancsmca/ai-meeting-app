package com.nibe.meeting.file;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

/** Supported uploads. The first bytes must fit the extension, so a renamed program is rejected. */
public enum FileType {

    MP3(Kind.RECORDING, "audio/mpeg", b -> startsWith(b, 0, "ID3") || mpegFrame(b, 0xE6, 0xE2)),
    AAC(Kind.RECORDING, "audio/aac", b -> startsWith(b, 0, "ID3") || mpegFrame(b, 0xF6, 0xF0)),
    WAV(Kind.RECORDING, "audio/wav", b -> startsWith(b, 0, "RIFF") && startsWith(b, 8, "WAVE")),
    M4A(Kind.RECORDING, "audio/mp4", b -> startsWith(b, 4, "ftyp")),
    MP4(Kind.RECORDING, "video/mp4", b -> startsWith(b, 4, "ftyp")),
    MOV(Kind.RECORDING, "video/quicktime", b -> startsWith(b, 4, "ftyp") || startsWith(b, 4, "moov")
            || startsWith(b, 4, "mdat") || startsWith(b, 4, "wide") || startsWith(b, 4, "free")),
    WEBM(Kind.RECORDING, "video/webm", b -> startsWith(b, 0, "\u001A\u0045\u00DF\u00A3")),
    PDF(Kind.TRANSCRIPT, "application/pdf", b -> startsWith(b, 0, "%PDF-")),
    DOCX(Kind.TRANSCRIPT, "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            b -> startsWith(b, 0, "PK\u0003\u0004")),
    TXT(Kind.TRANSCRIPT, "text/plain", FileType::looksLikeText),
    SRT(Kind.TRANSCRIPT, "text/plain", FileType::looksLikeText),
    VTT(Kind.TRANSCRIPT, "text/vtt", FileType::looksLikeText);

    public enum Kind {
        RECORDING,
        TRANSCRIPT
    }

    /** How many leading bytes {@link #matches} wants to see. */
    public static final int HEADER_SIZE = 4096;

    private final Kind kind;
    private final String contentType;
    private final Predicate<byte[]> signature;

    FileType(Kind kind, String contentType, Predicate<byte[]> signature) {
        this.kind = kind;
        this.contentType = contentType;
        this.signature = signature;
    }

    public static Optional<FileType> fromFileName(String name) {
        String extension = name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(type -> type.name().equals(extension)).findFirst();
    }

    public boolean matches(byte[] header) {
        return signature.test(header);
    }

    public Kind kind() {
        return kind;
    }

    public String contentType() {
        return contentType;
    }

    private static boolean startsWith(byte[] data, int offset, String expected) {
        byte[] bytes = expected.getBytes(StandardCharsets.ISO_8859_1);
        return data.length >= offset + bytes.length
                && Arrays.equals(data, offset, offset + bytes.length, bytes, 0, bytes.length);
    }

    private static boolean mpegFrame(byte[] data, int mask, int expected) {
        return data.length > 1 && (data[0] & 0xFF) == 0xFF && (data[1] & mask) == expected;
    }

    /** Text has no zero bytes, except in UTF-16, which starts with a byte order mark. */
    private static boolean looksLikeText(byte[] data) {
        if (startsWith(data, 0, "\u00FF\u00FE") || startsWith(data, 0, "\u00FE\u00FF")) {
            return true;
        }
        for (byte b : data) {
            if (b == 0) {
                return false;
            }
        }
        return true;
    }
}
