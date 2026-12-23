package com.nibe.meeting.transcript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nibe.meeting.file.FileType;
import com.nibe.meeting.job.JobFailedException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

class TranscriptParserTest {

    private final TranscriptParser parser = new TranscriptParser();

    @Test
    void readsSrtWithSpeakersAndWindowsLineEnds() throws IOException {
        assertThat(parse(FileType.SRT, """
                1
                00:00:01,500 --> 00:00:04,000
                Ana: We ship
                on Friday.

                2
                01:00:00,000 --> 01:00:02,250
                <i>Agreed.</i>
                """.replace("\n", "\r\n"))).containsExactly(
                new ParsedSegment("Ana", 1500L, 4000L, "We ship on Friday."),
                new ParsedSegment(null, 3_600_000L, 3_602_250L, "Agreed."));
    }

    @Test
    void readsVttVoiceTagsAndSkipsNotes() throws IOException {
        assertThat(parse(FileType.VTT, """
                WEBVTT

                NOTE internal remark

                intro
                00:03.000 --> 00:05.100 align:start
                <v Li Wei>Costs &lt; budget &amp; fine</v>
                """)).containsExactly(new ParsedSegment("Li Wei", 3000L, 5100L, "Costs < budget & fine"));
    }

    @Test
    void readsPlainTextWithTimesAndSpeakers() throws IOException {
        assertThat(parse(FileType.TXT, """
                Agenda: release

                [00:01:05] Ana María: The release is
                on Friday at 10:30.
                Ravi:
                I will test it.

                Everyone left.
                """)).containsExactly(
                new ParsedSegment(null, null, null, "Agenda: release"),
                new ParsedSegment("Ana María", 65_000L, null, "The release is on Friday at 10:30."),
                new ParsedSegment("Ravi", null, null, "I will test it."),
                new ParsedSegment(null, null, null, "Everyone left."));
    }

    @Test
    void readsOlderEncodings() throws IOException {
        for (Charset charset : List.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16, Charset.forName("windows-1252"))) {
            assertThat(parser.parse(FileType.TXT, new ByteArrayInputStream("Zoë: Größe".getBytes(charset))))
                    .as(charset.name()).containsExactly(new ParsedSegment("Zoë", null, null, "Größe"));
        }
    }

    @Test
    void readsDocxAndPdf() throws IOException {
        var out = new ByteArrayOutputStream();
        try (var docx = new XWPFDocument()) {
            docx.createParagraph().createRun().setText("Ana: Hello");
            docx.createParagraph().createRun().setText("Ravi: Hi");
            docx.write(out);
        }
        var expected = new ParsedSegment[] {
            new ParsedSegment("Ana", null, null, "Hello"), new ParsedSegment("Ravi", null, null, "Hi")};
        assertThat(parser.parse(FileType.DOCX, new ByteArrayInputStream(out.toByteArray()))).containsExactly(expected);
        assertThat(parser.parse(FileType.PDF, new ByteArrayInputStream(pdf("Ana: Hello", "Ravi: Hi"))))
                .containsExactly(expected);
    }

    @Test
    void explainsUnreadableFiles() {
        assertThatThrownBy(() -> parse(FileType.TXT, " \n ")).isInstanceOf(JobFailedException.class);
        assertThatThrownBy(() -> parse(FileType.PDF, "%PDF-broken")).isInstanceOf(JobFailedException.class);
        assertThatThrownBy(() -> parse(FileType.DOCX, "PK\u0003\u0004broken")).isInstanceOf(JobFailedException.class);
        assertThatThrownBy(() -> parser.parse(FileType.PDF, new ByteArrayInputStream(pdf())))
                .isInstanceOf(JobFailedException.class);
    }

    private List<ParsedSegment> parse(FileType type, String content) throws IOException {
        return parser.parse(type, new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] pdf(String... lines) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            var page = new PDPage();
            document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 700);
                for (String line : lines) {
                    content.showText(line);
                    content.newLineAtOffset(0, -15);
                }
                content.endText();
            }
            document.save(out);
        }
        return out.toByteArray();
    }
}
