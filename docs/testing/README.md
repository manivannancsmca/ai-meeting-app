# Tests

```powershell
cd backend; mvn verify                 # about 75 seconds, needs Docker
cd frontend; npm test
docker build --target test speech
node --test evaluation/score.test.mjs
```

They need no language model, no internet and no running application, and never touch your data.

## Where the required tests are

| Required | Test |
|---|---|
| Unit | All files ending with `Test` |
| Integration, REST API, repository | All files ending with `IT`. They send HTTP requests to the complete backend with a real PostgreSQL |
| Security, access control | `MeetingAccessIT`, `AuthFlowIT`, `LoginLimitIT`, `AssistantIT` |
| File upload | `FileTypeTest`, `FileProcessingIT` |
| Transcription | `TranscriptionIT`, `FasterWhisperProviderTest`, `speech/tests` |
| Summary, tasks, decisions | `MeetingNotesIT`, `EvidenceTest`, `DueDatesTest` |
| Search and answers | `AssistantIT`, `AnswerCheckTest`, `PromptTextTest`, `QuestionPlanTest`, `TranscriptChunkerTest` |
| Failing models | `LlmOrchestratorTest`, `LlmProvidersTest` |
| Token budget per user | `TokenBudgetIT` |
| Personal data | `PersonalDataTest`, `LlmOrchestratorTest`, `InsightGeneratorTest`, `AssistantIT` |
| Versions, archive, deletion | `LifecycleIT`, `TranscriptDiffTest`, `TranscriptPartTest` |
| Metrics without personal data | `MetricsIT` |

## Rules

- Speech recognition and language models are always replaced: `FakeSpeechProvider`, `FakeLlm`.
- PostgreSQL is never replaced, because the search and the job queue need it.
- Integration tests extend [IntegrationTest](../../backend/src/test/java/com/nibe/meeting/IntegrationTest.java). They share one database, so each test makes its own users.

## Quality of the AI

Tests check the code. Whether the notes are **good** is measured separately with real models: [Evaluation](evaluation.md).
