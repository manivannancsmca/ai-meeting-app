# Speech-to-text

How recordings become text, how to configure it, and what to expect from it.
For the way it was built, see the [phase 3 guide](../phases/phase-3-speech-to-text.md).

## Parts

| Part | Task |
|---|---|
| [speech/](../../speech/) | Small Python service: reads the media file, runs Faster-Whisper and separates the speakers |
| [SpeechToTextProvider](../../backend/src/main/java/com/nibe/meeting/speech/SpeechToTextProvider.java) | Java interface that hides which provider is used |
| [TranscriptionHandler](../../backend/src/main/java/com/nibe/meeting/speech/TranscriptionHandler.java) | Background job that calls the provider and stores the transcript |

## Settings

Set these in `.env`, then run `docker compose --profile app up -d`.

| Setting | Default | Meaning |
|---|---|---|
| `WHISPER_MODEL` | `large-v3-turbo` | `tiny`, `base`, `small`, `medium` or `large-v3-turbo`. Smaller models need less memory, but make more mistakes |
| `WHISPER_LANGUAGE` | empty | For recordings without a [chosen language](#language). Empty detects it, otherwise a code such as `en` |
| `WHISPER_THREADS` | `6` | Processor threads used while transcribing |
| `SPEAKER_SEPARATION` | `true` | Marks who is speaking. `false` is faster, and all lines start as "Unknown speaker" |

A new model is downloaded once, at the next start, and kept in the Docker volume `speech-models`.
The container may use up to 5 GB of memory (`mem_limit` in [docker-compose.yml](../../docker-compose.yml)); a larger model may need more.

## Language

Users choose the spoken language in the **Files** tab before they upload a recording. "Detect automatically" is the default.
After a wrong choice, **Transcribe again or in another language** below the file makes a new transcript.
The earlier one stays in the history, and the notes are written again.

**Recordings that mix Hindi and English: choose Hindi.** Measured with 130 seconds of a real recording, 2026-12-23:

| Model | Language | Seconds with text | Result |
|---|---|---|---|
| `small` | detected: Hindi | 72 | Large gaps, mostly unreadable |
| `large-v3-turbo` | detected: English | 111 to 130 | Hindi parts partly invented in English |
| `large-v3-turbo` | chosen: Hindi | 128 | Readable, confidence 0.83 to 0.89 |

The complete recording (12 minutes) took 9 minutes. Its text grew from 3,314 to 8,047 characters, and the average confidence from 0.52
to 0.81. A few gaps of up to 10 seconds remain. This was one recording, and nobody compared the text word by word. Other languages were not measured.
To offer another language, add its code to `LANGUAGES` in
[FileService.java](../../backend/src/main/java/com/nibe/meeting/file/FileService.java) and to
[languages.js](../../frontend/src/utils/languages.js).

## Measured on the development computer

`large-v3-turbo` with speaker separation needed 61 seconds for 3 minutes of synthetic English speech. The other values are older:
model `small`, 6 threads, no graphics card, synthetic English speech, 2026-12-23:

| Test | Result |
|---|---|
| 10 minutes of speech | 73 seconds |
| Peak memory with a recording of 3 h 57 min | 1.4 GB, measured during its first 100 seconds |
| Places with missing words in 14 minutes of speech | 0 |

The faster batch mode of Faster-Whisper (`BatchedInferencePipeline`) is not used on purpose. It needed 55 seconds for 10 minutes,
but left out whole sentences at 14 places in the same 14 minutes, mostly near the borders of its 30-second pieces.

Real meetings with noise, accents or several people talking at once will be less accurate than this clean test speech.
Accuracy on real recordings has not been measured; that belongs to the evaluation in phase 8.

## Who is speaking

[speakers.py](../../speech/speakers.py) tells voices apart with two small models that are part of the image:
pyannote segmentation 3.0 finds the turns, 3D-Speaker CAM++ compares the voices. Nothing leaves the computer.

1. The turns of each 10-minute part are found and grouped by voice.
2. Voices are compared with those of earlier parts, so that a person keeps the same number.
3. Whisper's text is cut where the speaker changes, but only between sentences.

The result is "Speaker 1", "Speaker 2", ... in the order in which they are first heard. **The models know voices, not names.**
Users name each speaker once in the transcript editor; the search and the chat then use the names. The notes have to be written again.

Measured on 2026-12-23:

| Test | Result |
|---|---|
| Number of speakers in 4 short recordings of real people (2 to 4 speakers) and 2 synthetic meetings | Correct in all 6 |
| Words given to the right speaker, synthetic meeting with 3 speakers | 416 of 419 |
| Same numbers in both parts of a 12-minute recording with 3 speakers | Yes |
| Additional time | About 40% of the time that Whisper needs |
| Peak memory with the 12-minute recording | 1.4 GB |

The limits in `speakers.py` were chosen with these same recordings. Real meetings with noise, one distant microphone or many people
have not been measured and will be less accurate.

## Protocol

`POST /transcribe` with the file as request body, and `?language=hi` for a chosen language. The answer has one JSON object per line:

```json
{"type": "info", "model": "large-v3-turbo", "durationMs": 39529}
{"type": "segment", "startMs": 0, "endMs": 2100, "text": "Good morning everyone.", "confidence": 0.881, "speaker": 1}
{"type": "progress", "positionMs": 39529}
{"type": "done", "language": "en"}
```

- `speaker` is a number from 1, or null when no voice was recognized.
- An answer without `done` is incomplete and is never stored.
- `waiting` lines are sent while another recording is being transcribed.
- Status 422 means that the file is the problem. Its message is shown to the user and the job is not repeated.
- The service has no login. Docker Compose opens its port only on this computer. In production, do not make it public.

## Limits

- **Speakers:** very short answers, similar voices and people talking at once can be given to the wrong speaker. One person can
  also become two. Correct single lines with "Only this line", or give both speakers the same name.
- **Voices are not remembered** between meetings. Voice profiles would be sensitive personal data.
- **Confidence** is calculated by Whisper for passages of up to 30 seconds, so neighbouring lines share a value.
  Lines below 0.5 are marked "Please check". This limit is a first guess, not a measured one.
- **Languages:** one language per recording. Without a choice, it is detected in the first part that contains speech.
- **Length:** up to 4 hours and 500 MB.

## Adding a provider

1. Write a class that implements `SpeechToTextProvider`, with `@ConditionalOnProperty(name = "app.speech.provider", havingValue = "...")`.
2. Set `app.speech.provider` in [application.yml](../../backend/src/main/resources/application.yml).

Providers outside this computer, such as Google, receive the complete recording. Clarify that with the business first.
