"""Speech service: receives a recording and streams back its text, one JSON object per line.

Streaming has two advantages for recordings that take an hour to process: the caller sees progress,
and when the caller goes away (for example because the meeting was deleted) the work stops.
"""

import json
import logging
import math
import os
import tempfile
import threading
import time
from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import StreamingResponse
from faster_whisper import WhisperModel
from faster_whisper.tokenizer import _LANGUAGE_CODES as LANGUAGES

from audio import SAMPLE_RATE, UnreadableRecording, decode, split
from speakers import SpeakerModel, Speakers, by_speaker

MODEL = os.getenv("WHISPER_MODEL") or "large-v3-turbo"
LANGUAGE = os.getenv("WHISPER_LANGUAGE") or None  # for recordings without a chosen language. None: detect
DEVICE = os.getenv("WHISPER_DEVICE") or "cpu"
THREADS = int(os.getenv("WHISPER_THREADS") or 6)
SEPARATE_SPEAKERS = (os.getenv("SPEAKER_SEPARATION") or "true").lower() == "true"
MAX_BYTES = 500 * 1024 * 1024  # same limit as the backend
MAX_SECONDS = 4 * 3600

log = logging.getLogger("uvicorn.error")
one_at_a_time = threading.Lock()  # two transcriptions at once would only slow each other down


def load_model():
    # Not BatchedInferencePipeline: it is a little faster, but leaves out sentences about every 30 seconds.
    return WhisperModel(MODEL, device=DEVICE, compute_type="int8", cpu_threads=THREADS)


def load_speaker_model():
    return SpeakerModel(THREADS) if SEPARATE_SPEAKERS else None


@asynccontextmanager
async def lifespan(app: FastAPI):
    # The first start downloads the model. Until it is loaded, the port is closed and the backend waits.
    log.info("Loading speech model %s", MODEL)
    app.state.model = load_model()
    app.state.speaker_model = load_speaker_model()
    yield


app = FastAPI(title="Speech service", lifespan=lifespan)


@app.get("/health")
def health():
    return {"status": "UP", "model": MODEL}


@app.post("/transcribe")
async def transcribe(request: Request, language: str | None = None):
    """The request body is the recording itself. Answers 422 when the file cannot be transcribed."""
    if language and language not in LANGUAGES:
        raise HTTPException(422, "The speech model does not know this language.")
    with tempfile.NamedTemporaryFile() as file:
        size = 0
        async for chunk in request.stream():
            size += len(chunk)
            if size > MAX_BYTES:
                raise HTTPException(413, "This recording is too large.")
            await run_in_threadpool(file.write, chunk)
        file.flush()
        start = time.monotonic()
        try:
            audio = await run_in_threadpool(decode, file.name, MAX_SECONDS)
        except UnreadableRecording as error:
            raise HTTPException(422, str(error)) from error
        prepare_ms = round((time.monotonic() - start) * 1000)
    return ClosingResponse(
        lines(app.state.model, audio, prepare_ms, app.state.speaker_model, language or LANGUAGE),
        media_type="application/x-ndjson",
    )


class ClosingResponse(StreamingResponse):
    """Ends the work as soon as the caller goes away.

    Without this, an abandoned generator keeps waiting in memory and never releases one_at_a_time.
    """

    def __init__(self, generator, **options):
        super().__init__(generator, **options)
        self.generator = generator

    async def __call__(self, scope, receive, send):
        try:
            await super().__call__(scope, receive, send)
        finally:
            self.generator.close()


def lines(model, audio, prepare_ms=0, speaker_model=None, language=None):
    while not one_at_a_time.acquire(timeout=10):
        yield line(type="waiting")
    try:
        yield line(type="info", model=MODEL, durationMs=len(audio) * 1000 // SAMPLE_RATE, prepareMs=prepare_ms)
        speakers = Speakers(speaker_model) if speaker_model else None
        for offset, part in split(audio):
            turns = find_turns(speakers, part)
            segments, info = model.transcribe(
                part,
                language=language,
                vad_filter=True,  # skips silence, where Whisper tends to invent text
                condition_on_previous_text=False,  # otherwise one mistake can repeat itself through a long recording
                word_timestamps=bool(turns),  # needed to cut a segment where the speaker changes
            )
            for segment in segments:
                language = info.language  # the first part with speech decides for the whole recording
                confidence = round(min(1.0, math.exp(segment.avg_logprob)), 3)
                for start, end, text, speaker in pieces(segment, turns):
                    yield line(
                        type="segment",
                        startMs=round((offset + start) * 1000),
                        endMs=round((offset + end) * 1000),
                        text=text.strip(),
                        confidence=confidence,
                        speaker=speaker,
                    )
            yield line(type="progress", positionMs=round((offset + len(part) / SAMPLE_RATE) * 1000))
        # Without this line the caller knows that the text is incomplete.
        yield line(type="done", language=language)
    finally:
        one_at_a_time.release()


def find_turns(speakers, part):
    if speakers is None:
        return []
    try:
        return speakers.find(part)
    except Exception:  # a transcript without speakers is better than none
        log.exception("The speakers of this part could not be separated")
        return []


def pieces(segment, turns):
    """Yields (start, end, text, speaker number or None)."""
    if not turns or not segment.words:
        yield segment.start, segment.end, segment.text, None
        return
    for words, speaker in by_speaker(segment.words, turns):
        yield words[0].start, words[-1].end, "".join(word.word for word in words), speaker


def line(**values) -> str:
    return json.dumps(values, ensure_ascii=False) + "\n"
