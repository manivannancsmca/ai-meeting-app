package com.nibe.meeting.file;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class FileTypeTest {

    @Test
    void findsTypeByExtensionIgnoringCase() {
        assertThat(FileType.fromFileName("Weekly call.MP4")).contains(FileType.MP4);
        assertThat(FileType.fromFileName("notes.txt.exe")).isEmpty();
        assertThat(FileType.fromFileName("no-extension")).isEmpty();
    }

    @Test
    void acceptsRealHeaders() {
        assertThat(FileType.MP4.matches(latin("\0\0\0\u0018ftypmp42"))).isTrue();
        assertThat(FileType.WAV.matches(latin("RIFF\0\0\0\0WAVE"))).isTrue();
        assertThat(FileType.MP3.matches(new byte[] {(byte) 0xFF, (byte) 0xFB, 0})).isTrue();
        assertThat(FileType.AAC.matches(new byte[] {(byte) 0xFF, (byte) 0xF1, 0})).isTrue();
        assertThat(FileType.WEBM.matches(new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3})).isTrue();
        assertThat(FileType.TXT.matches("Größe".getBytes(StandardCharsets.UTF_16))).isTrue();
    }

    @Test
    void rejectsContentThatDoesNotFitTheType() {
        byte[] program = latin("MZ\u0090\0\u0003\0");
        for (FileType type : FileType.values()) {
            assertThat(type.matches(program)).as(type.name()).isFalse();
        }
        assertThat(FileType.MP3.matches(new byte[] {(byte) 0xFF, (byte) 0xF1})).isFalse();
    }

    private static byte[] latin(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }
}
