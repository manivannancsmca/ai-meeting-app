package com.nibe.meeting.speech;

import com.nibe.meeting.config.SpeechProperties;
import com.nibe.meeting.job.JobFailedException;
import com.nibe.meeting.job.JobPostponedException;
import com.nibe.meeting.job.JobProgress;
import com.nibe.meeting.transcript.ParsedSegment;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.BufferedReader;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls our Faster-Whisper service (folder speech/). It answers with one JSON object per line while it works.
 *
 * <p>Uses the plain Java connection on purpose: it limits the wait for each line instead of the whole answer,
 * which may take hours, and disconnect() stops the service at once instead of reading the rest of the answer.
 */
@Component
@ConditionalOnProperty(name = "app.speech.provider", havingValue = "faster-whisper")
public class FasterWhisperProvider implements SpeechToTextProvider {

    private static final int CONNECT_TIMEOUT_MS = 5000;

    private final SpeechProperties properties;
    private final JsonMapper json;
    private final Timer preparation;
    private final Timer recognition;
    private final Counter recordedSeconds;

    public FasterWhisperProvider(SpeechProperties properties, JsonMapper json, MeterRegistry meters) {
        this.properties = properties;
        this.json = json;
        this.preparation = Timer.builder("speech.preparation")
                .description("Reading a recording and turning it into plain sound").register(meters);
        this.recognition = Timer.builder("speech.recognition")
                .description("Turning the sound of a recording into text").register(meters);
        this.recordedSeconds = Counter.builder("speech.recorded").baseUnit("seconds")
                .description("Length of the recordings that were turned into text").register(meters);
    }

    @Override
    public Transcription transcribe(Resource recording, String language, JobProgress progress) throws IOException {
        long size = recording.contentLength(); // fails here, before calling the service, if the file is missing
        String path = language == null ? "/transcribe" : "/transcribe?language=" + language;
        var connection = (HttpURLConnection) properties.url().resolve(path).toURL().openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/octet-stream");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout((int) properties.readTimeout().toMillis());
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(size);
            connect(connection);
            try (InputStream content = recording.getInputStream(); OutputStream body = connection.getOutputStream()) {
                content.transferTo(body);
            }
            int status = connection.getResponseCode();
            if (status == 422) {
                throw new JobFailedException(json.readTree(connection.getErrorStream()).path("detail").asString());
            }
            if (status != 200) {
                throw new IOException("Speech service answered with status " + status);
            }
            return read(connection.getInputStream(), progress);
        } finally {
            connection.disconnect();
        }
    }

    private static void connect(HttpURLConnection connection) throws IOException {
        try {
            connection.connect();
        } catch (ConnectException | UnknownHostException | java.net.SocketTimeoutException e) {
            throw new JobPostponedException("Waiting for the speech service. It may still be starting.");
        }
    }

    private Transcription read(InputStream answer, JobProgress progress) throws IOException {
        var reader = new BufferedReader(new InputStreamReader(answer, StandardCharsets.UTF_8));
        List<ParsedSegment> segments = new ArrayList<>();
        JsonNode info = null;
        long start = System.nanoTime();
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            JsonNode entry = json.readTree(line);
            switch (entry.path("type").asString()) {
                case "waiting" -> progress.report(0);
                case "info" -> {
                    info = entry;
                    start = System.nanoTime();
                    progress.report(0);
                }
                case "segment" -> {
                    long end = entry.path("endMs").asLong();
                    segments.add(new ParsedSegment(speaker(entry), entry.path("startMs").asLong(), end,
                            entry.path("text").asString(), entry.path("confidence").floatValue()));
                    progress.report(percent(end, info));
                }
                case "progress" -> progress.report(percent(entry.path("positionMs").asLong(), info));
                case "done" -> {
                    preparation.record(Duration.ofMillis(info.path("prepareMs").asLong()));
                    recognition.record(Duration.ofNanos(System.nanoTime() - start));
                    recordedSeconds.increment(info.path("durationMs").asLong() / 1000.0);
                    return new Transcription(info.path("model").asString(), entry.path("language").asString(), segments);
                }
                default -> throw new IOException("Unexpected answer from the speech service");
            }
        }
        throw new EOFException("The speech service stopped before the end of the recording");
    }

    /** The service only knows voices, so users give them their names. Null when it could not tell. */
    private static String speaker(JsonNode entry) {
        int number = entry.path("speaker").asInt(0);
        return number > 0 ? "Speaker " + number : null;
    }

    /** At most 99: the job is only complete when its result is stored. */
    private static int percent(long positionMs, JsonNode info) {
        return (int) Math.min(99, 100 * positionMs / Math.max(1, info.path("durationMs").asLong()));
    }
}
