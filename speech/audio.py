"""Turns any audio or video file into the 16 kHz mono sound that Whisper expects."""

from pathlib import Path

import av
import numpy as np

SAMPLE_RATE = 16_000
BYTES_PER_SAMPLE = 2

# Some media formats can point to other files or web addresses. An upload must never make us open those.
SAFE_INPUT = {"protocol_whitelist": "file", "format_whitelist": "mp3,aac,wav,mov,matroska"}


class UnreadableRecording(Exception):
    """The file itself is the problem, so trying again cannot help. The message is shown to the user."""


def decode(path: str, max_seconds: int) -> np.ndarray:
    # PyAV contains the FFmpeg libraries, so no separate FFmpeg program or intermediate file is needed.
    samples = bytearray()
    limit = max_seconds * SAMPLE_RATE * BYTES_PER_SAMPLE
    try:
        with av.open(Path(path), options=SAFE_INPUT) as container:
            if not container.streams.audio:
                raise UnreadableRecording("This recording contains no sound.")
            resampler = av.AudioResampler(format="s16", layout="mono", rate=SAMPLE_RATE)
            for packet in container.demux(container.streams.audio[0]):
                try:
                    frames = packet.decode()
                except av.error.InvalidDataError:
                    continue  # skip a damaged part and keep the rest
                for frame in frames:
                    for part in resampler.resample(frame):
                        samples += part.to_ndarray().tobytes()
                # Checked while decoding: a small file can contain days of silence.
                if len(samples) > limit:
                    raise UnreadableRecording(f"Recordings can be up to {max_seconds // 3600} hours long.")
            for part in resampler.resample(None):
                samples += part.to_ndarray().tobytes()
    except av.error.FFmpegError as error:
        raise UnreadableRecording("This recording is damaged and cannot be read.") from error
    if not samples:
        raise UnreadableRecording("This recording contains no sound.")
    return np.frombuffer(samples, dtype=np.int16)


def split(audio: np.ndarray, part_seconds: int = 600, search_seconds: int = 30):
    """Yields (start in seconds, sound) parts, so that memory use does not grow with the length of a recording.

    Each cut is made at the quietest moment near the end of a part, so that no word is cut in two.
    """
    step = SAMPLE_RATE // 5
    start = 0
    while start < len(audio):
        end = start + part_seconds * SAMPLE_RATE
        if end >= len(audio):
            end = len(audio)
        else:
            tail = audio[end - search_seconds * SAMPLE_RATE : end].astype(np.float32).reshape(-1, step)
            quietest = int(np.square(tail).mean(axis=1).argmin())
            end += -search_seconds * SAMPLE_RATE + quietest * step + step // 2
        yield start / SAMPLE_RATE, audio[start:end].astype(np.float32) / 32768
        start = end
