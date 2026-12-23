# Database

PostgreSQL 18 with pgvector. The diagram is in the [blueprint, section 7](../../PROJECT_DEVELOPMENT_REQUIREMENTS.md#7-database-schema).

## Tables

| Tables | Content |
|---|---|
| `users`, `roles`, `user_roles` | Accounts |
| `refresh_tokens` | Hashes of sign-in tokens. Deleted when expired |
| `login_attempts` | Counters against password guessing. Only hashes, deleted when expired |
| `workspaces`, `workspace_members` | Prepared for several companies |
| `meetings`, `meeting_participants` | Meetings, and who may see them |
| `meeting_files` | Uploaded files. The content is in the file storage |
| `processing_jobs` | Background work, and who started it |
| `transcript_versions`, `transcript_segments`, `meeting_speakers` | Transcripts. Each correction is a new version |
| `meeting_summaries`, `summary_points` | Summaries. Each run is a new version |
| `meeting_action_items`, `meeting_action_item_history` | Tasks and their changes |
| `meeting_decisions` | Decisions |
| `transcript_chunks` | Pieces of text for the search, with vectors. Can be rebuilt |
| `meeting_notes_cache` | Earlier answers of the model. Can be rebuilt |
| `llm_usage_logs` | Tokens, time and cost of each model call, and the user who caused it |
| `audit_logs` | Who did what and when. Only IDs |

## Change the schema

1. Add a file `V9__what_changes.sql` to [db/migration](../../backend/src/main/resources/db/migration/). **Never change a file that already ran.**
2. Change the entity. At the start, Hibernate compares both and refuses to run if they differ.
3. Run `mvn verify`. The tests build the database from all files.

Flyway applies new files when the backend starts.

## Good to know

- Deleting a meeting deletes everything that belongs to it, except the audit log and the usage log.
- Meeting content in backups stays there until the backup is deleted.
- Vectors are compared exactly, without a vector index. Each search only looks at the meetings of one person, so this is fast and misses nothing.
- Look into the local database: `docker exec -it ai-meeting-postgres-1 psql -U meeting -d meeting`
