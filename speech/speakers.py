"""Finds out which parts of a recording were spoken by the same voice. It knows voices, not names.

Everything runs inside this container; the models are part of the image. See docs/speech-to-text for measurements.
"""

import os
from dataclasses import dataclass

import numpy as np
import sherpa_onnx

from audio import SAMPLE_RATE

MODELS = os.getenv("SPEAKER_MODELS") or "/speaker-models"
# Voices inside one part: a higher value merges more voices, a lower one splits one person into several.
SAME_VOICE_DISTANCE = 0.7
# Voices in different parts of a long recording: how similar they have to be to count as one person.
SAME_VOICE_SIMILARITY = 0.55
VOICE_SAMPLE_SECONDS = 30
MAX_PAUSE = 0.6  # seconds between two words; after a longer pause somebody else may be speaking
MAX_DISTANCE = 1.0  # seconds between a sentence and the nearest voice that was found


@dataclass
class Turn:
    start: float
    end: float
    speaker: int


class SpeakerModel:
    """The two models. They are loaded once and keep nothing about a recording."""

    def __init__(self, threads: int):
        voice = sherpa_onnx.SpeakerEmbeddingExtractorConfig(model=f"{MODELS}/voice.onnx", num_threads=threads)
        self.separation = sherpa_onnx.OfflineSpeakerDiarization(
            sherpa_onnx.OfflineSpeakerDiarizationConfig(
                segmentation=sherpa_onnx.OfflineSpeakerSegmentationModelConfig(
                    pyannote=sherpa_onnx.OfflineSpeakerSegmentationPyannoteModelConfig(model=f"{MODELS}/turns.onnx"),
                    num_threads=threads,
                ),
                embedding=voice,
                clustering=sherpa_onnx.FastClusteringConfig(num_clusters=-1, threshold=SAME_VOICE_DISTANCE),
                min_duration_on=0.3,
                min_duration_off=0.5,
            )
        )
        self.extractor = sherpa_onnx.SpeakerEmbeddingExtractor(voice)

    def turns(self, sound: np.ndarray) -> list[Turn]:
        found = self.separation.process(sound).sort_by_start_time()
        return [Turn(turn.start, turn.end, turn.speaker) for turn in found]

    def voice(self, sound: np.ndarray) -> np.ndarray:
        """A list of numbers that is similar for sounds of the same voice."""
        stream = self.extractor.create_stream()
        stream.accept_waveform(SAMPLE_RATE, sound)
        stream.input_finished()
        voice = np.array(self.extractor.compute(stream))
        return voice / max(np.linalg.norm(voice), 1e-9)


class Speakers:
    """The voices of one recording, numbered from 1 in the order in which they are first heard."""

    def __init__(self, model):
        self.model = model
        self.voices: list[np.ndarray] = []  # sums, so that a voice heard more often is known better

    def find(self, sound: np.ndarray) -> list[Turn]:
        """The turns of one part of the recording. Each part numbers its voices anew, so they are matched here."""
        turns = self.model.turns(sound)
        found = {}
        for local in dict.fromkeys(turn.speaker for turn in turns):
            own = [sound[int(t.start * SAMPLE_RATE) : int(t.end * SAMPLE_RATE)] for t in turns if t.speaker == local]
            found[local] = self.model.voice(np.concatenate(own)[: VOICE_SAMPLE_SECONDS * SAMPLE_RATE])
        numbers = self._match(found)
        return [Turn(turn.start, turn.end, numbers[turn.speaker]) for turn in turns]

    def _match(self, found: dict[int, np.ndarray]) -> dict[int, int]:
        # Most similar pairs first. Two voices of the same part are never the same person.
        pairs = sorted(
            ((float(voice @ known / np.linalg.norm(known)), local, number)
             for local, voice in found.items() for number, known in enumerate(self.voices, 1)),
            reverse=True,
        )
        numbers = {}
        for similarity, local, number in pairs:
            if similarity >= SAME_VOICE_SIMILARITY and local not in numbers and number not in numbers.values():
                numbers[local] = number
        for local, voice in found.items():
            if local in numbers:
                self.voices[numbers[local] - 1] = self.voices[numbers[local] - 1] + voice
            else:
                self.voices.append(voice)
                numbers[local] = len(self.voices)
        return numbers


def by_speaker(words, turns: list[Turn]):
    """Cuts the words of one Whisper segment where the speaker changes. Yields (words, speaker or None).

    Whole sentences are assigned, not words: the borders of turns are too rough to cut inside a sentence.
    """
    group, speaker = [], None
    for sentence in _sentences(words):
        current = _speaker_of(sentence, turns)
        if group and current != speaker:
            yield group, speaker
            group = []
        group, speaker = group + sentence, current
    if group:
        yield group, speaker


def _sentences(words):
    sentence = []
    for word in words:
        if sentence and (word.start - sentence[-1].end > MAX_PAUSE or sentence[-1].word.rstrip().endswith((".", "?", "!", "。", "？", "！"))):
            yield sentence
            sentence = []
        sentence.append(word)
    if sentence:
        yield sentence


def _speaker_of(sentence, turns: list[Turn]) -> int | None:
    start, end = sentence[0].start, sentence[-1].end
    spoken = {}
    for turn in turns:
        overlap = min(end, turn.end) - max(start, turn.start)
        if overlap > 0:
            spoken[turn.speaker] = spoken.get(turn.speaker, 0) + overlap
    if spoken:
        return max(spoken, key=spoken.get)
    nearest = min(turns, key=lambda t: max(t.start - end, start - t.end), default=None)
    if nearest and max(nearest.start - end, start - nearest.end) <= MAX_DISTANCE:
        return nearest.speaker
    return None
