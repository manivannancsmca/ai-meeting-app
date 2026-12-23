"""The speech model is replaced by a fake: its quality is measured separately, not asserted."""

import asyncio
import io
import json
import wave
from types import SimpleNamespace

import numpy as np
import pytest
from fastapi.testclient import TestClient

import audio
import main
from speakers import Turn


class FakePipeline:
    fail = False

    def transcribe(self, sound, **options):
        def segments():
            words = [
                SimpleNamespace(word=" Grüße an alle.", start=0.0, end=1.0),
                SimpleNamespace(word=" Danke.", start=1.0, end=1.5),
            ]
            yield SimpleNamespace(
                start=0.0, end=1.5, text=" Grüße an alle. Danke. ", avg_logprob=-0.1,
                words=words if options["word_timestamps"] else None,
            )
            if self.fail:
                raise RuntimeError("model crashed")

        return segments(), SimpleNamespace(language=options["language"] or "de")


@pytest.fixture
def pipeline():
    return FakePipeline()


@pytest.fixture
def client(monkeypatch, pipeline):
    monkeypatch.setattr(main, "load_model", lambda: pipeline)
    monkeypatch.setattr(main, "load_speaker_model", lambda: None)
    with TestClient(main.app) as client:
        yield client


def wav(seconds, rate=44_100, channels=2):
    target = io.BytesIO()
    with wave.open(target, "wb") as file:
        file.setnchannels(channels)
        file.setsampwidth(2)
        file.setframerate(rate)
        file.writeframes(bytes(int(seconds * rate) * channels * 2))
    return target.getvalue()


def test_streams_info_segments_and_end(client):
    response = client.post("/transcribe", content=wav(2))
    info, segment, progress, done = [json.loads(line) for line in response.text.splitlines()]
    assert info["durationMs"] == pytest.approx(2000, abs=20)
    assert info["prepareMs"] >= 0
    assert segment == {"type": "segment", "startMs": 0, "endMs": 1500, "text": "Grüße an alle. Danke.",
                       "confidence": 0.905, "speaker": None}
    assert progress["positionMs"] == info["durationMs"]
    assert done == {"type": "done", "language": "de"}


def test_uses_the_chosen_language(client):
    text = client.post("/transcribe?language=hi", content=wav(1)).text
    assert text.endswith('{"type": "done", "language": "hi"}\n')
    assert client.post("/transcribe?language=xx", content=wav(1)).status_code == 422


def test_segments_are_cut_where_the_speaker_changes():
    class TwoVoices:
        def turns(self, sound):
            return [Turn(0, 1, 0), Turn(1, 2, 1)]

        def voice(self, sound):
            return np.eye(2)[int(sound[0] > 0.5)]

    samples = np.repeat(np.array([0, 32767], np.int16), audio.SAMPLE_RATE)
    segments = [json.loads(entry) for entry in main.lines(FakePipeline(), samples, 0, TwoVoices())][1:-2]
    assert [(s["text"], s["startMs"], s["endMs"], s["speaker"]) for s in segments] == [
        ("Grüße an alle.", 0, 1000, 1),
        ("Danke.", 1000, 1500, 2),
    ]


def test_uses_the_model_that_keeps_every_sentence(monkeypatch):
    """BatchedInferencePipeline lost whole sentences, see docs/speech-to-text."""
    model = object()
    monkeypatch.setattr(main, "WhisperModel", lambda *args, **options: model)
    assert main.load_model() is model


def test_unreadable_file_is_explained(client):
    response = client.post("/transcribe", content=b"not a recording")
    assert response.status_code == 422
    assert response.json()["detail"] == "This recording is damaged and cannot be read."
    assert client.post("/transcribe", content=wav(0)).status_code == 422


def test_playlist_cannot_open_other_files(client, tmp_path):
    secret = tmp_path / "secret.wav"
    secret.write_bytes(wav(1))
    playlist = f"#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:1,\nfile://{secret}\n#EXT-X-ENDLIST\n"
    assert client.post("/transcribe", content=playlist.encode()).status_code == 422


def test_too_long_recording_is_refused(tmp_path):
    path = tmp_path / "long.wav"
    path.write_bytes(wav(3, rate=8000, channels=1))
    with pytest.raises(audio.UnreadableRecording):
        audio.decode(str(path), max_seconds=2)


def test_crash_never_looks_complete_and_frees_the_model(client, pipeline):
    pipeline.fail = True
    with pytest.raises(RuntimeError):
        client.post("/transcribe", content=wav(1))
    pipeline.fail = False
    assert client.post("/transcribe", content=wav(1)).text.endswith('{"type": "done", "language": "de"}\n')


def test_disconnected_caller_frees_the_model(pipeline):
    response = main.ClosingResponse(main.lines(pipeline, np.zeros(16_000, np.int16)))

    async def receive():
        await asyncio.sleep(60)

    async def send(message):
        if message["type"] == "http.response.body":
            raise OSError("connection lost")

    for version in ("2.3", "2.4"):  # Starlette notices a lost connection in two different ways
        with pytest.raises(BaseException):
            asyncio.run(response({"type": "http", "asgi": {"spec_version": version}}, receive, send))
        assert not main.one_at_a_time.locked()


def test_long_recordings_are_cut_in_silence():
    rate = audio.SAMPLE_RATE
    sound = np.full(25 * rate, 1000, np.int16)
    sound[int(8.5 * rate) : 9 * rate] = 0
    parts = list(audio.split(sound, part_seconds=10, search_seconds=5))
    assert sum(len(part) for _, part in parts) == len(sound)
    assert 8.5 < parts[1][0] < 9
    assert all(len(part) <= 10 * rate for _, part in parts)
