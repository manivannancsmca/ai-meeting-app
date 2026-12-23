# Phase 3: Transcription and transcript editor

**Result:** upload a recording and a transcript with times appears by itself. You can correct the text and name the speakers.

## Built in this order

1. **Speech service** ([speech/](../../speech/)), tested alone with real speech in every supported format.
2. **Tables.** [V3__speech_and_corrections.sql](../../backend/src/main/resources/db/migration/V3__speech_and_corrections.sql)
3. **Jobs that run for an hour** (`job`): progress, heartbeat, separate lanes, waiting.
4. **Provider and job** (`speech`).
5. **Corrections** (`transcript`).
6. **Editor**, then browser, disconnect and restart checks.

## From recording to transcript

```mermaid
sequenceDiagram
  participant W as Job worker
  participant S as Speech service
  participant D as PostgreSQL
  W->>D: Claim job
  W->>S: Send recording
  S->>S: Read sound, cut into 10-minute parts at quiet moments
  loop each sentence
    S-->>W: Text, times, confidence
    W->>D: Save progress
  end
  S-->>W: done
  W->>D: Save transcript and complete job in one transaction
```

## Decisions and their reasons

| Decision | Reason |
|---|---|
| The service answers line by line | Shows progress, and stops the work when the meeting is deleted |
| FFmpeg is used as a library (PyAV) inside the service | No second program and no intermediate audio files |
| Recordings are processed in 10-minute parts | Memory use stayed at 2.3 GB instead of 4.6 GB in a test with an almost 4-hour file |
| Two job lanes, quick and slow | A text import does not wait behind an hour of audio |
| Running jobs send a heartbeat | After a crash, the job starts again within about two minutes, however long it is |
| If the speech service is off, the job waits | Nothing fails only because a service is still starting |
| Every saved correction is a new version | The original is never lost, and phase 4 can tell which version a summary used |
| The editor sends the version it started from | Two people cannot silently overwrite each other |

## Which transcript wins?

A meeting shows its newest transcript version.

- A recording is transcribed automatically only if the meeting has no transcript yet. Otherwise a button offers it.
- Uploading a transcript file stops a running transcription, so it cannot replace your text later.

## Naming speakers quickly

Recordings arrive with "Speaker 1", "Speaker 2" and so on. Click **Correct transcript**, click a speaker and enter the name.
"All lines of this speaker" is already chosen, so each person is named once.

Without separated speakers, work from top to bottom:

1. Click the first speaker, enter a name and keep "From here until the speaker changes".
2. Go to the line where somebody else starts and do the same.

"All lines of this speaker" renames one person everywhere.

## Read the code in this order

1. [main.py](../../speech/main.py) and [audio.py](../../speech/audio.py)
2. [FasterWhisperProvider.java](../../backend/src/main/java/com/nibe/meeting/speech/FasterWhisperProvider.java)
3. [TranscriptionHandler.java](../../backend/src/main/java/com/nibe/meeting/speech/TranscriptionHandler.java) and [JobWorker.java](../../backend/src/main/java/com/nibe/meeting/job/JobWorker.java)
4. [TranscriptService.java](../../backend/src/main/java/com/nibe/meeting/transcript/TranscriptService.java)
5. [transcriptEdit.js](../../frontend/src/utils/transcriptEdit.js) and [TranscriptEditor.jsx](../../frontend/src/components/TranscriptEditor.jsx)

Settings, measurements and limits: [Speech-to-text](../speech-to-text/README.md).

## Limits to know

- Speakers were not separated in this phase. This was added later, see [Speech-to-text](../speech-to-text/README.md#who-is-speaking).
- One recording is transcribed at a time; others wait.
- After a crash a transcription starts from the beginning, not where it stopped.
- Older versions are stored but cannot be opened yet (phase 6).
- The editor shows all lines at once. Transcripts with thousands of lines may feel slow; this was not measured.
