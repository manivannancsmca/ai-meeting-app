# Architecture

The decisions and diagrams are in the [blueprint, sections 4 to 6](../../PROJECT_DEVELOPMENT_REQUIREMENTS.md#4-architecture-decisions). This page shows how to find your way in the code.

## From a recording to an answer

| Step | Where |
|---|---|
| 1. Upload, check the real file type, save | `file/FileService` |
| 2. Store a job in the database, in the same transaction | `job/JobQueue` |
| 3. A worker takes the job and calls its handler | `job/JobWorker` |
| 4. Speech to text, or reading a transcript file | `speech/TranscriptionHandler`, `transcript/TranscriptImportHandler` |
| 5. Save the transcript as a new version, queue the next two jobs | `transcript/TranscriptService` |
| 6. Write notes, and check each against the transcript | `insight/MeetingNotesHandler`, `InsightGenerator`, `Evidence` |
| 7. Make the text searchable | `rag/SearchIndexHandler` |
| 8. Answer questions | `rag/AssistantService` |

Paths are below [backend/src/main/java/com/nibe/meeting](../../backend/src/main/java/com/nibe/meeting/).

## Rules of the code

- **One package for each subject.** It has its own controller, service, repository, entities and response records.
- **Controllers** only translate HTTP. **Services** hold rules and transactions.
- **Entities never leave the backend.** Response records have a static `from(...)` method, which does the work of a mapper.
- **Interfaces** exist only where a second implementation is planned: `SpeechToTextProvider`, `FileStorage`, `Embedder`.
- **Access to a meeting** is always checked by `MeetingAccess.require`.
- **All language model calls** go through `LlmOrchestrator`.
- **Expected errors** are an `ApiException` with a message for the user. Everything else becomes "Something went wrong" and is logged.

## Frontend

| Folder in `frontend/src` | Content |
|---|---|
| `api/` | All calls to the backend, including the renewal of the sign-in |
| `pages/` | One file for each address |
| `components/`, `hooks/`, `utils/` | Shared parts |

## Add something

- **Another speech provider:** implement `SpeechToTextProvider`, choose it with `app.speech.provider`.
- **Another language model:** add it to `app.llm` in [application.yml](../../backend/src/main/resources/application.yml). A new provider also needs a few lines in `LlmConfig`.
- **Another background step:** add a `JobType` and a `JobHandler`.
- **S3 storage:** implement `FileStorage`.
