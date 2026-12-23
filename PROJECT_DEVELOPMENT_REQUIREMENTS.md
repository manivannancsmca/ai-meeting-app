# AI Meeting Notes and Knowledge Assistant: Development Blueprint

This is the main design document. It is written before the code and updated at the end of each phase.
The original request is in [ai-meeting-app-requirement.txt](ai-meeting-app-requirement.txt).
Progress is tracked in [section 19](#19-implementation-roadmap).

## 1. Business requirements

People lose the outcome of meetings: who agreed to do what, what was decided, and why.
The application turns a recording or transcript into a summary, action items and decisions, and lets users
ask questions across all meetings they are allowed to see.

| Goal | How we know it works |
|---|---|
| Less manual note taking | A recording becomes a structured summary without typing |
| Trustworthy output | Every action item, decision and answer links to a transcript segment |
| Reusable knowledge | Questions can span several meetings |
| Confidentiality | No user can read, search or infer content of a meeting they cannot access |

## 2. Functional requirements

| Area | Scope |
|---|---|
| Users | Register, login, logout, roles, audit log |
| Meetings | Create, edit, archive, delete, participants, sharing |
| Files | Audio, video and transcript upload, validation, duplicate detection |
| Speech | Transcription, timestamps, speaker labels, manual correction |
| AI notes | Summary with versions, action items, decisions |
| Assistant | Questions over one or many meetings, with citations |
| Lifecycle | Transcript versions, selective reprocessing |

## 3. Non-functional requirements

- **Security:** access is checked in the backend for every request; retrieval filters by access inside the SQL query.
- **Reliability:** long work runs as persistent background jobs with retries; a restart loses nothing.
- **Maintainability:** one deployable backend, one frontend, no speculative abstractions.
- **Privacy:** transcripts, prompts, audio and passwords are never written to logs.
- **Portability:** everything runs locally with Docker Compose, with no cloud key required.

## 4. Architecture decisions

| # | Decision | Reason | Revisit when |
|---|---|---|---|
| 1 | Modular monolith, packages by feature | One team, one database; simple transactions and debugging | A module needs independent scaling |
| 2 | PostgreSQL + **pgvector**, not Qdrant | Text, permissions and vectors change in one transaction, so there is no sync problem. Access filtering is a plain SQL join. Suitable for the assumed volume (up to a few million chunks) | Tens of millions of chunks or measured slow search |
| 3 | Job queue in a PostgreSQL table (`FOR UPDATE SKIP LOCKED`) | Durable, retryable, works with several backend instances | Thousands of jobs per minute |
| 4 | No Redis, no Kafka | Nothing needs them. Login limits are shared through PostgreSQL | The database gets too busy with jobs or limits |
| 5 | **Faster-Whisper** in a small Python service as default speech provider | Free, private, and faster than original Whisper on CPU | Accuracy or speaker separation is not sufficient |
| 6 | FFmpeg turns every recording into 16 kHz mono sound, as a library inside the speech service | One input format for the model, no extra program or files | A cloud provider needs small uploads |
| 7 | JWT access token (15 min) plus rotating refresh token in an HttpOnly cookie | Stateless API; the long-lived token is not readable by JavaScript | Company single sign-on: switch to OAuth2/OIDC |
| 8 | `workspace_id` on meetings from day one | Adding tenancy later is expensive; one column now is cheap | - |
| 9 | Files behind a storage interface: local disk now, S3-compatible in production | Uploaded files must not live inside the container | - |
| 10 | Transcript corrections create a new version | The original is kept; summaries can name the version they used | - |

## 5. Technology selection

Versions checked against Maven Central, npm and Docker Hub on 2026-12-22.

| Technology | Version | Note |
|---|---|---|
| Java | 25 | LTS |
| Spring Boot | 4.2.1 | Manages Hibernate 7.4, Flyway 12, Security 7.2, Testcontainers 2 |
| Spring AI | 2.1.1 | Works with Boot 4.2.1 |
| Resilience4j | 2.4.0 | Core library only |
| PostgreSQL / pgvector | 18 / 1.0.0 | One image: `pgvector/pgvector:1.0.0-pg18` |
| React / Vite / Tailwind | 19.3 / 8.4 / 4.3 | JavaScript, no TypeScript |

**Speech-to-text comparison**

| Option | Cost | Private | Speaker separation | Verdict |
|---|---|---|---|---|
| Whisper | Free | Yes | No | Slower than Faster-Whisper for the same models |
| Faster-Whisper | Free | Yes | No, needs an extra model | **Default** |
| Google Speech-to-Text | Paid | No | Yes | Possible later provider |
| Gemini audio | Paid | No | Labels by prompt, less precise times | **Optional** second provider |

## 6. Architecture

```mermaid
flowchart LR
  UI[React app] -->|REST + JWT| API[Spring Boot backend]
  API --> PG[(PostgreSQL + pgvector)]
  API --> FS[(File storage)]
  W[Job worker, same process] --> PG
  W --> FS
  W --> STT[Speech service: FFmpeg + Faster-Whisper]
  API --> ORCH[LLM orchestrator]
  W --> ORCH
  ORCH --> OLL[Ollama]
  ORCH --> GEM[Gemini, optional]
  API -.metrics, logs, traces.-> OBS[Prometheus, Loki, Jaeger, Grafana]
```

Backend packages, each with its own controller, service, repository, entity and DTOs:

`auth` · `user` · `workspace` · `meeting` · `file` · `job` · `transcript` · `speech` · `insight` (summary, actions, decisions) · `rag` · `llm` · `audit` · `common`

## 7. Database schema

```mermaid
erDiagram
  users ||--o{ user_roles : has
  roles ||--o{ user_roles : in
  users ||--o{ refresh_tokens : owns
  workspaces ||--o{ workspace_members : has
  users ||--o{ workspace_members : joins
  workspaces ||--o{ meetings : contains
  users ||--o{ meetings : owns
  meetings ||--o{ meeting_participants : has
  meetings ||--o{ meeting_files : has
  meetings ||--o{ processing_jobs : runs
  meetings ||--o{ transcript_versions : has
  meetings ||--o{ meeting_speakers : has
  meeting_speakers ||--o{ transcript_segments : speaks
  transcript_versions ||--o{ transcript_segments : has
  meetings ||--o{ meeting_summaries : versions
  meetings ||--o{ meeting_notes_cache : remembers
  meetings ||--o{ meeting_action_items : has
  meeting_action_items ||--o{ meeting_action_item_history : logs
  meetings ||--o{ meeting_decisions : has
  transcript_versions ||--o{ transcript_chunks : embeds
  meeting_summaries ||--o{ summary_points : lists
  transcript_segments ||--o{ summary_points : proves
  transcript_segments ||--o{ meeting_action_items : proves
  transcript_segments ||--o{ meeting_decisions : proves
  meetings ||--o{ llm_usage_logs : causes
  users ||--o{ llm_usage_logs : pays
```

- Keys are UUIDs. Times are `timestamptz`. Tables carry `created_at` and `updated_at` where rows change.
- `transcript_chunks` holds the text range, `vector(1024)` embedding (model `bge-m3`) and a full-text column.
- There is no `meeting_transcripts` table: it would hold nothing beyond `transcript_versions`. The highest version is the current transcript.
- There are no `llm_providers` and `llm_models` tables: models are part of the configuration. `llm_usage_logs` stores the names.
- Only segments store transcript text permanently. Chunks and `meeting_notes_cache` (answers of the model for unchanged text) are derived data and can be rebuilt.
- `login_attempts` counts attempts under a hash of the account and address, so it stores no personal data.
- `meeting_files` has a SHA-256 checksum, unique per meeting, to prevent duplicate processing.
- Tables are created by Flyway in the phase that first needs them, so each migration is easy to review.

## 8. API specification

Base path `/api/v1`. Errors use RFC 9457 problem details. Lists are paged. Live docs: `/swagger-ui.html`.

| Method and path | Purpose | Phase |
|---|---|---|
| POST `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` | Accounts and tokens | 1 |
| GET `/users/me` | Current user | 1 |
| GET, POST `/meetings`; GET, PUT, DELETE `/meetings/{id}` | Meetings | 2 |
| POST `/meetings/{id}/participants`; PUT `.../{participantId}/access`; DELETE `.../{participantId}` | Participants and access | 2 |
| POST, GET `/meetings/{id}/files` | Upload; list with processing status | 2 |
| POST `/files/{id}/link`; GET `/files/{id}/content` | Signed link; playback and download | 2 |
| POST `/jobs/{id}/retry` | Restart failed processing | 2 |
| GET, PATCH `/meetings/{id}/transcript` | Read; correct text and speakers as a new version | 2, 3 |
| POST `/files/{id}/transcription` | Transcribe a recording that was not transcribed automatically | 3 |
| GET `/meetings/{id}/summaries/current`, `/{version}`; POST `/summaries` | Current state, older versions, write again | 4 |
| GET, POST, PUT, DELETE `/meetings/{id}/action-items`, `/meetings/{id}/decisions` | Notes | 4 |
| GET `/meetings/{id}/action-items/{itemId}/history` | Changes of an action item | 4 |
| POST `/assistant/questions` | Ask, optionally for one meeting | 5 |
| GET `/assistant/budget` | Tokens used today and the daily limit | 8 |
| GET `/meetings/{id}/transcript/versions`, `.../{version}`; POST `.../{version}/restore` | History, changes of a version, restore | 6 |
| GET `/meetings/{id}/summaries` | List of summary versions | 6 |
| PUT, DELETE `/meetings/{id}/archive`; GET `/meetings?archived=true` | Archive, move back, list | 6 |
| DELETE `/files/{id}` | Delete one file | 6 |

## 9. Audio and video workflow

```mermaid
sequenceDiagram
  participant U as User
  participant A as API
  participant D as PostgreSQL
  participant W as Worker
  participant S as Speech service
  U->>A: Upload file
  A->>A: Check size, extension, real content type, checksum
  A->>D: Save file record and job in one transaction
  A-->>U: 202 Accepted
  W->>D: Claim job
  W->>S: Send file
  S->>S: FFmpeg, then transcribe
  S-->>W: Segments with timestamps and confidence, one by one
  W->>D: Heartbeat and progress
  W->>D: Save transcript version, queue next jobs
```

Failures retry with growing delays, then the job becomes `FAILED` and the user can retry it.

## 10. Speech-to-text workflow

- One `SpeechToTextProvider` interface; the provider is chosen by configuration.
- Details, settings and measurements: [docs/speech-to-text](docs/speech-to-text/README.md).
- Speakers are separated by voice with two small local models and get numbers. We do not guess names; a user names each speaker once.
- TXT, PDF, DOCX, SRT and VTT transcripts skip this step and are parsed directly.

## 11. Summary workflow

Transcript segments are numbered, sent to the model, and returned as JSON matching a fixed schema.
Long transcripts are summarised in parts and then combined. Title, date and participants come from the database,
not the model. Every point must cite segment numbers; points citing unknown segments are dropped.
After a correction, only changed parts are sent to the model again: [lifecycle](docs/meeting-processing/lifecycle.md).
Each run is stored as a new version. All rules: [docs/meeting-processing](docs/meeting-processing/README.md).

## 12. Action item workflow

Rules enforced in code, not only in the prompt:

- No valid segment reference: rejected.
- Assignee does not match a participant, or evidence is weak: saved as "needs confirmation".
- Due date is only stored when the cited text contains a date expression.
- Items edited by a user are never overwritten by regeneration. All edits go to the history table.

## 13. Decision workflow

Types: `CONFIRMED`, `PROPOSED`, `OPEN`, `REJECTED`. When the model is unsure, the type is `PROPOSED`, never `CONFIRMED`.
A segment reference is mandatory. Users can correct the type.

## 14. RAG architecture

```mermaid
flowchart LR
  Q[Question] --> AU[Allowed meeting IDs] --> RW[Add the previous question]
  RW --> V[Vector search] & K[Full-text search]
  V & K --> F[Rank fusion] --> C[Fit context window] --> L[LLM] --> CV[Check citations] --> ANS[Answer]
```

- Chunks follow speaker turns, up to 900 characters with one shared line, and keep their time range.
- One SQL query applies the access rules; both searches are limited to its result. Forbidden text never reaches the application, so it cannot leak through the model.
- Reciprocal rank fusion is the first reranker: no extra model to run. A dedicated reranker is added only if the evaluation shows a need.
- Task lists ("pending action items") come directly from the database. Other questions also get matching tasks, decisions and notes.
- Every sentence needs a valid source, and its numbers must appear there.
- If nothing relevant is found, the reply says so without calling the model.
- Details: [docs/rag](docs/rag/README.md).

## 15. LLM routing

| Task | First choice | Fallback |
|---|---|---|
| Summary, action items, decisions, answers | `llama3.1:8b` | Gemini, only when it is switched on |
| Embeddings | `bge-m3` | None: vectors of different models cannot be mixed |

`llama3.2:3b` missed most decisions in a first test, so it is not used for notes. Details: [docs/llm-orchestration](docs/llm-orchestration/README.md).

Routes live in configuration. The orchestrator adds timeout, retry, circuit breaker, rate limit, daily token budget per user, usage logging and cost estimate.
Sending transcripts to Gemini is **off by default** because it leaves the local environment. Known names, email addresses and long numbers are replaced first.
Model choices are starting points to be confirmed by the evaluation in phase 8.

## 16. Security requirements

- BCrypt password hashes; refresh tokens stored only as hashes, rotated on use, and all revoked if an old one is reused.
- Roles: `USER`, `ADMIN`. Meeting access: `OWNER`, `EDITOR`, `VIEWER`.
- A meeting without access returns 404, so its existence is not revealed.
- Admins manage users but do not automatically read meeting content.
- File names are never used as storage paths. Real content type is checked, not only the extension.
- Transcripts, questions and the history are untrusted input to the model: they are delimited, known orders are removed or refused, the model has no tools, and output is validated.
- Audit log for login, access changes, downloads and deletions.
- Login attempts are limited by account and address. Registration can be switched off.
- Content Security Policy; containers without administrator rights; API documentation off unless it is switched on.
- Details, and what is not included: [docs/security/README.md](docs/security/README.md).

## 17. Monitoring and observability

Prometheus metrics, Loki logs, OpenTelemetry traces in Jaeger, Grafana dashboards. Optional Docker profile `monitoring`.
Metric labels never contain user or meeting IDs. Logs and traces contain IDs, but never content.
Metrics, alerts and dashboards: [docs/observability/README.md](docs/observability/README.md).

## 18. Deployment architecture

**Local:** Docker Compose; one `.env` file; ports chosen not to clash with `ai-rag-app` and `rag-ui-app`.

| Service | Port | | Service | Port |
|---|---|---|---|---|
| Frontend | 5174 | | Grafana | 3001 |
| Backend | 8090 | | Prometheus | 9091 |
| PostgreSQL | 5433 | | Metrics of the backend | 8091, not published |
| Speech service | 8095 | | Trace UI | 16687 |

**One server (built and tested):** the same containers plus [docker-compose.prod.yml](docker-compose.prod.yml): HTTPS, only the web server
reachable, automatic restart, backup and restore. Guide and checklist: [docs/deployment/README.md](docs/deployment/README.md).

**Several servers (design only):** backend copies behind a load balancer; managed PostgreSQL with point-in-time recovery; private encrypted
S3-compatible bucket; secrets from a secret manager; a retention job once the business has decided the period.

## 19. Implementation roadmap

Each phase ends with something you can run, its tests, and a guide in [docs/phases/](docs/phases/).
The topic folders requested under `docs/` (security, rag, api and so on) are written in the phase that builds each topic.

| Phase | Result | Status |
|---|---|---|
| 0 | Blueprint | Done |
| 1 | Project setup, database, login, app layout | Done |
| 2 | Meetings, sharing, uploads, transcript import, background jobs | Done |
| 3 | Audio and video transcription, transcript editor | Done |
| 4 | LLM orchestration, summary, action items, decisions | Done |
| 5 | RAG assistant with citations | Done |
| 6 | Versioning, selective reprocessing, archive, delete | Done |
| 7 | Metrics, logs, traces, dashboards | Done |
| 8 | Evaluation dataset, login rate limit, hardening, production guide | Done |

## 20. Testing strategy

- **Unit:** parsers, validation, citation and evidence rules, routing and fallback.
- **Integration:** real PostgreSQL through Testcontainers; H2 is not used because pgvector and job locking need PostgreSQL.
- **Security:** every endpoint tested as anonymous, stranger, viewer, editor and owner.
- **External services:** speech and LLM calls are always faked in automated tests.
- **Evaluation:** separate from automated tests, because model quality is measured, not asserted. Results: [docs/testing/evaluation.md](docs/testing/evaluation.md).
- Overview of all tests: [docs/testing/README.md](docs/testing/README.md).

## 21. Risks and mitigation

| Risk | Mitigation |
|---|---|
| Local models are slow without a GPU | Background jobs, small models for small tasks, optional Gemini |
| About 16 GB of memory is shared with other containers | Reuse one Ollama; optional services behind Compose profiles |
| Model invents content | Mandatory references checked in code; user confirmation |
| Access leak through search | Access filter inside SQL and dedicated tests |
| Hidden instructions in a transcript | Delimited input, no tools, validated output |
| Recording without consent | Legal question for the business; see below |
| Too little memory when several language models are loaded | Seen on the development computer, where Docker stood still for minutes. Give a server 32 GB, and do not share Ollama with other applications |

## Assumptions and open questions

**Assumptions used until you say otherwise**

1. Registration is open and creates a personal workspace.
2. The largest upload is 500 MB.
3. Deleting a meeting is permanent and removes its files, transcript and vectors.
4. The interface is in English; transcripts may be in other languages.
5. Archiving hides a meeting from lists and from questions about all meetings, for everybody. It does not lock it.
6. A file can be deleted by the owner or by the editor who uploaded it. The transcript made from it stays.
7. Decision categories are product, technical, budget, planning, people and other. The requirement does not define them.

**Open questions**

1. The UI design shows *Upgrade to Pro*, *Integrations* and *Comments*, which are not in the requirement. They are left out until confirmed.
2. The design uses the name "SummarAIze" and spells it two ways. Is this the product name?
3. How long must recordings be kept, and is participant consent recorded?
4. May any meeting content be sent to Gemini?
5. Is company single sign-on needed?
