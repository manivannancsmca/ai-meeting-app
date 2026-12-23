# Phase 2: Meetings, sharing, files and transcript import

**Result:** you can create a meeting, share it, upload a recording or transcript, watch the processing status,
read the transcript, and click a time to jump to that moment in the recording.

## Built in this order

1. **Tables.** [V2__meetings_files_jobs_transcripts.sql](../../backend/src/main/resources/db/migration/V2__meetings_files_jobs_transcripts.sql)
2. **Access rules** (`meeting`), because everything else depends on them.
3. **File upload and storage** (`file`).
4. **Background jobs** (`job`).
5. **Transcript reading** (`transcript`).
6. **Screens**, then a browser check with two users.

## Who may do what

| | Viewer | Editor | Owner |
|---|---|---|---|
| Read, play, download | Yes | Yes | Yes |
| Edit details, upload, retry | | Yes | Yes |
| Share, delete | | | Yes |

Everyone else gets "not found", so they cannot learn that the meeting exists.
All features ask one class: [MeetingAccess.java](../../backend/src/main/java/com/nibe/meeting/meeting/MeetingAccess.java).

## What happens to an upload

```mermaid
flowchart LR
  U[Upload] --> C{Type, size, content, duplicate}
  C -->|bad| E[Error message]
  C -->|good| S[Store file] --> D[Save file and job together]
  D --> W[Worker claims job] --> P[Read transcript]
  P -->|ok| V[New transcript version]
  P -->|bad file| F[Failed, with the reason]
  P -->|technical problem| R[Try again, at most 3 times]
```

- The first bytes of a file must fit its extension, so a renamed program is refused.
- The result and "completed" are saved in one transaction. A crash cannot lose a job or store its result twice.
- Browsers cannot send a login token from an audio or video player. The player therefore uses a signed link that is valid for one user,
  one file and four hours. Access is checked again on every use, so withdrawing access works at once.

## Transcript formats that are understood

- SRT and WebVTT, including WebVTT speaker names.
- TXT, PDF and DOCX with lines such as `[00:01:05] Ana: We ship on Friday.` Time and speaker are both optional.
- If no speaker is stated, the app shows "Unknown speaker" and does not guess. A short heading such as `Open points:` can be
  mistaken for a speaker; you can correct it in the transcript editor (phase 3).

## Read the code in this order

1. [MeetingAccess.java](../../backend/src/main/java/com/nibe/meeting/meeting/MeetingAccess.java)
2. [FileService.java](../../backend/src/main/java/com/nibe/meeting/file/FileService.java)
3. [JobQueue.java](../../backend/src/main/java/com/nibe/meeting/job/JobQueue.java) and [JobWorker.java](../../backend/src/main/java/com/nibe/meeting/job/JobWorker.java)
4. [TranscriptParser.java](../../backend/src/main/java/com/nibe/meeting/transcript/TranscriptParser.java)
5. [MeetingPage.jsx](../../frontend/src/pages/MeetingPage.jsx)

## Limits to know

- Email addresses are not verified, so check the address before you share a confidential meeting.
- A single file cannot be deleted yet, only the whole meeting (phase 6).
- Scanned PDFs contain pictures instead of text and are reported as unreadable.
