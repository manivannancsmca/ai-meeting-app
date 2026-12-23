# Phase 6: The life of a meeting

**Result:** transcripts have a readable history, corrections only cause the work they really need, and meetings and files can be archived or deleted.

## Try it

1. Open a meeting, tab **Transcript**, **Correct transcript**. Change a line and save.
2. Click **History**. Each version shows who made it and which lines changed. Choose Version 1, then **Restore this version**.
3. Tab **Summary**: the notes are marked as outdated. Click **Update notes**.
4. Click the box icon at the top to archive the meeting. Find it under **Meetings & recordings** with the filter **Archived**.
5. Tab **Files**: delete a file with the bin icon. Its transcript stays.

## Built in this order

1. **Simulation** of small corrections: how many pieces of a transcript change? It decided where a transcript is cut.
2. **Database:** [V6__lifecycle.sql](../../backend/src/main/resources/db/migration/V6__lifecycle.sql).
3. **Backend:** versions and comparison (`transcript`), reuse of answers and vectors (`insight`, `rag`), archive (`meeting`), deletion (`file`).
4. **Screens**, then checks in the browser and with the real model.

All rules are in [After the notes](../meeting-processing/lifecycle.md).

## Decisions and their reasons

| Decision | Reason |
|---|---|
| Reuse is decided by a fingerprint of the complete request | No list of "what changed" to maintain. A new prompt or model is noticed by itself |
| The text decides where it is cut | One removed line would otherwise change all following parts |
| Notes are not updated by themselves after a correction | It takes minutes, and more corrections often follow |
| Restoring adds a version | Nothing is lost, and restoring can be undone |
| Versions are compared when somebody looks | Nothing more to store. Git's method is fast when little changed |
| Archived meetings can still be changed | The requirement does not ask for a lock |
| Deleting a file keeps the transcript | A large or private recording can go while the notes stay |

## Read the code in this order

1. [TranscriptService.java](../../backend/src/main/java/com/nibe/meeting/transcript/TranscriptService.java), method `save`
2. [TranscriptDiff.java](../../backend/src/main/java/com/nibe/meeting/transcript/TranscriptDiff.java) and its [test](../../backend/src/test/java/com/nibe/meeting/transcript/TranscriptDiffTest.java)
3. [TranscriptPart.java](../../backend/src/main/java/com/nibe/meeting/insight/TranscriptPart.java), method `split`, and [NotesCache.java](../../backend/src/main/java/com/nibe/meeting/insight/NotesCache.java)
4. [SearchIndexHandler.java](../../backend/src/main/java/com/nibe/meeting/rag/SearchIndexHandler.java)
5. [FileService.java](../../backend/src/main/java/com/nibe/meeting/file/FileService.java), method `delete`
6. [LifecycleIT.java](../../backend/src/test/java/com/nibe/meeting/lifecycle/LifecycleIT.java)
7. [TranscriptHistory.jsx](../../frontend/src/components/TranscriptHistory.jsx)

## Measured

| Check | Result |
|---|---|
| Notes after restoring the text they were written from (real model) | Under 0.1 s and no request to the model. The first run needed 4 requests and about 7 minutes of model time; Ollama was also busy with another application |
| Backend restarted while the notes were being written (real model) | The job continued after the finished step |
| One corrected line in a transcript of 3 parts (automated test, simulated model) | 3 of 10 requests |

A job interrupted by a restart is continued after two minutes. Until then, the next waiting job runs first.

## Also repaired

- After a transcript import, its job could fail later while the transcript stayed. A new recording would then have replaced that transcript without asking.
- Deleting files made a new case possible: times of a transcript whose file is gone would have played in another recording. They are now plain text.
