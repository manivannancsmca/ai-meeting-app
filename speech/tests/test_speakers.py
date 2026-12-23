"""The rules around the voice models. How well the models hear is measured separately, see docs/speech-to-text."""

from types import SimpleNamespace

import numpy as np

import main
from audio import SAMPLE_RATE
from speakers import SpeakerModel, Speakers, Turn, by_speaker


def words(*entries):
    return [SimpleNamespace(word=" " + text, start=start, end=end) for text, start, end in entries]


def split(entries, turns):
    return [("".join(w.word for w in group).strip(), speaker) for group, speaker in by_speaker(entries, turns)]


def test_cuts_between_sentences_where_the_speaker_changes():
    spoken = words(("Any", 0, 0.3), ("questions?", 0.3, 1), ("Yes,", 1.1, 1.4), ("one.", 1.4, 2), ("Listen.", 2.1, 3))
    assert split(spoken, [Turn(0, 1.05, 1), Turn(1.05, 3, 2)]) == [("Any questions?", 1), ("Yes, one. Listen.", 2)]


def test_rough_borders_do_not_cut_a_sentence():
    spoken = words(("We", 0, 0.5), ("start", 0.5, 1), ("today.", 1, 1.5), ("Good.", 1.6, 2.5))
    assert split(spoken, [Turn(0, 1.2, 1), Turn(1.2, 2.5, 2)]) == [("We start today.", 1), ("Good.", 2)]


def test_a_pause_separates_speakers_without_punctuation():
    spoken = words(("hello", 0, 0.5), ("hi", 1.5, 2))
    assert split(spoken, [Turn(0, 0.6, 1), Turn(1.4, 2, 2)]) == [("hello", 1), ("hi", 2)]


def test_does_not_guess_when_no_voice_is_near():
    turns = [Turn(0, 1, 1)]
    assert split(words(("Near.", 1.5, 2)), turns) == [("Near.", 1)]
    assert split(words(("Far.", 9, 10)), turns) == [("Far.", None)]


class FakeModel:
    """The value of the sound decides who speaks."""

    VOICES = {1: np.array([1.0, 0, 0]), 2: np.array([0, 1.0, 0]), 3: np.array([0, 0, 1.0])}

    def turns(self, sound):
        seconds = sound[::SAMPLE_RATE]
        order = list(dict.fromkeys(seconds))  # like the real model, each part numbers its voices from 0
        return [Turn(i, i + 1, order.index(value)) for i, value in enumerate(seconds)]

    def voice(self, sound):
        return self.VOICES[int(sound[0])]


def sound(*who):
    return np.repeat(np.array(who, np.float32), SAMPLE_RATE)


def test_recognizes_voices_again_in_the_next_part():
    speakers = Speakers(FakeModel())
    assert [t.speaker for t in speakers.find(sound(1, 2, 1))] == [1, 2, 1]
    assert [t.speaker for t in speakers.find(sound(2, 3, 1))] == [2, 3, 1]


def test_two_voices_of_one_part_never_become_one_person():
    speakers = Speakers(FakeModel())
    voice = np.array([1.0, 0, 0])
    assert speakers._match({0: voice}) == {0: 1}
    assert sorted(speakers._match({0: voice, 1: voice}).values()) == [1, 2]


def test_the_real_models_load_and_accept_silence():
    speakers = Speakers(SpeakerModel(threads=1))
    assert speakers.find(np.zeros(3 * SAMPLE_RATE, np.float32)) == []
    assert speakers.find(np.zeros(100, np.float32)) == []


def test_a_failing_voice_model_does_not_cost_the_transcript():
    class Broken:
        def turns(self, sound):
            raise RuntimeError("broken")

    assert main.find_turns(Speakers(Broken()), sound(1)) == []
