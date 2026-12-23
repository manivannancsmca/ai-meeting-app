package com.nibe.meeting.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nibe.meeting.config.SpeechProperties;
import com.nibe.meeting.job.JobFailedException;
import com.nibe.meeting.job.JobPostponedException;
import com.nibe.meeting.job.JobStoppedException;
import com.nibe.meeting.transcript.ParsedSegment;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import tools.jackson.databind.json.JsonMapper;

/** Talks to a small local server that behaves like the speech service. */
class FasterWhisperProviderTest {

    private static final Resource RECORDING = new ByteArrayResource("sound".getBytes(StandardCharsets.UTF_8));
    private static final String INFO = "{\"type\":\"info\",\"model\":\"small\",\"durationMs\":4000}\n";
    private static final String SEGMENT =
            "{\"type\":\"segment\",\"startMs\":0,\"endMs\":2000,\"text\":\"Grüße\",\"confidence\":0.5}\n";

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private HttpServer server;
    private FasterWhisperProvider provider;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
        provider = new FasterWhisperProvider(new SpeechProperties("faster-whisper",
                URI.create("http://localhost:" + server.getAddress().getPort()), Duration.ofMillis(500)), new JsonMapper(), meters);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsTheRecordingAndReadsTheText() throws IOException {
        List<String> received = new ArrayList<>();
        server.createContext("/transcribe", exchange -> {
            received.add(String.valueOf(exchange.getRequestURI().getQuery()));
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write((INFO + SEGMENT + SEGMENT.replace("0.5}", "0.5,\"speaker\":2}") + "{\"type\":\"progress\",\"positionMs\":4000}\n{\"type\":\"done\",\"language\":\"de\"}\n").getBytes(StandardCharsets.UTF_8));
            }
        });
        List<Integer> progress = new ArrayList<>();
        Transcription result = provider.transcribe(RECORDING, "hi", progress::add);
        assertThat(received).containsExactly("language=hi", "sound");
        assertThat(result).isEqualTo(new Transcription("small", "de",
                List.of(new ParsedSegment(null, 0L, 2000L, "Grüße", 0.5f),
                        new ParsedSegment("Speaker 2", 0L, 2000L, "Grüße", 0.5f))));
        assertThat(progress).containsExactly(0, 50, 50, 99);
        assertThat(meters.get("speech.recorded").counter().count()).isEqualTo(4);
        assertThat(meters.get("speech.recognition").timer().count()).isEqualTo(1);
    }

    @Test
    void badRecordingIsAPermanentFailure() {
        answer(422, "{\"detail\":\"This recording contains no sound.\"}");
        assertThatThrownBy(() -> provider.transcribe(RECORDING, null, p -> { }))
                .isInstanceOf(JobFailedException.class).hasMessage("This recording contains no sound.");
    }

    @Test
    void incompleteAnswerIsNeverAccepted() {
        answer(200, INFO + SEGMENT);
        assertThatThrownBy(() -> provider.transcribe(RECORDING, null, p -> { })).isInstanceOf(IOException.class);
    }

    @Test
    void unreachableServicePostponesTheJob() {
        server.stop(0);
        assertThatThrownBy(() -> provider.transcribe(RECORDING, null, p -> { })).isInstanceOf(JobPostponedException.class);
    }

    @Test
    void givesUpOnASilentServiceAndDisconnectsWhenTheJobIsStopped() throws Exception {
        CountDownLatch disconnected = new CountDownLatch(1);
        server.createContext("/transcribe", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, 0);
            OutputStream body = exchange.getResponseBody();
            body.write(INFO.getBytes(StandardCharsets.UTF_8));
            body.flush();
            try {
                Thread.sleep(1000);
                for (int i = 0; i < 100; i++) {
                    body.write(SEGMENT.getBytes(StandardCharsets.UTF_8));
                    body.flush();
                    Thread.sleep(20);
                }
            } catch (IOException e) {
                disconnected.countDown();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertThatThrownBy(() -> provider.transcribe(RECORDING, null, p -> { })).isInstanceOf(SocketTimeoutException.class);
        assertThat(disconnected.await(5, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> provider.transcribe(RECORDING, null, p -> {
            throw new JobStoppedException();
        })).isInstanceOf(JobStoppedException.class);
    }

    private void answer(int status, String text) {
        server.createContext("/transcribe", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(status, 0);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(text.getBytes(StandardCharsets.UTF_8));
            }
        });
    }
}
