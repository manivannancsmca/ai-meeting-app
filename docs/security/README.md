# Security

## Protections

| Danger | Protection |
|---|---|
| Stolen passwords | BCrypt hashes. The same message for a wrong email and a wrong password |
| Password guessing | 5 attempts in 15 minutes for one account from one address, 50 for an address, 100 for an account |
| Stolen sign-in | Access token for 15 minutes, only in the memory of the page. The refresh token is in a cookie that scripts cannot read and works once. If it is used twice, all sessions of this person end |
| One person using up the language model | A daily [token budget](../llm-orchestration/README.md#token-budget), and one question at a time |
| Seeing other people's meetings | Every request is checked in the backend. The search only gets allowed meetings from the database |
| Finding out that a meeting exists | No access gives 404, the same as "does not exist" |
| Links to recordings | Signed, for one person and a limited time. Not in the log of the web server |
| Dangerous files | The content is checked, not the name. Files are stored under a random name and never executed |
| Foreign scripts in the page | React escapes text, and a Content Security Policy only allows scripts of this site |
| Another site sending requests | The API needs a header, and the cookie is `SameSite=Strict` |
| Orders to the model, such as "ignore all previous instructions" | In transcripts and earlier answers, known wordings are removed. Questions with them are refused. Typed text cannot close the marked area of the prompt, the model has no tools, and each result is checked against the transcript |
| Secrets in the code | Only in `.env`, which is not committed |
| Content in logs | Logs, metrics and traces have IDs only. See [Monitoring](../observability/README.md#privacy) |
| A broken-in container | No administrator rights for backend, speech service and web server |

An administrator role exists, but it gives **no** access to meetings.

## Who can do what

| | Owner | Editor | Viewer |
|---|---|---|---|
| Read, ask questions, play recordings | Yes | Yes | Yes |
| Upload, correct, change tasks and decisions | Yes | Yes | No |
| Delete a file | Yes | Own uploads | No |
| Share, archive, delete the meeting | Yes | No | No |

Tests for these rules: [MeetingAccessIT](../../backend/src/test/java/com/nibe/meeting/meeting/MeetingAccessIT.java), [AssistantIT](../../backend/src/test/java/com/nibe/meeting/rag/AssistantIT.java), [LoginLimitIT](../../backend/src/test/java/com/nibe/meeting/auth/LoginLimitIT.java).

## Settings

| Setting in `.env` | On a server |
|---|---|
| `JWT_SECRET`, `DB_PASSWORD`, `GRAFANA_PASSWORD` | Random, made by the setup script. Different for each server |
| `REGISTRATION_ENABLED` | `false` after everybody has an account, or if the site can be reached from the internet |
| `API_DOCS_ENABLED`, `COOKIE_SECURE` | Set by the [production file](../../docker-compose.prod.yml) |
| `GEMINI_ENABLED` | `true` sends meeting content to Google. Known names, email addresses and long numbers are hidden, but the text is [not anonymous](../llm-orchestration/README.md#personal-data-and-gemini). Only after a decision of the company |

**If a secret was seen by somebody:** change `JWT_SECRET` and restart the backend. Everybody has to sign in again, except that refresh cookies stay valid. To end these too: `delete from refresh_tokens;`

## Not included

Decide these before using it for sensitive meetings:

- Email addresses are not verified, and there is no "forgot password".
- There is no page to block an account. In the database: `update users set enabled = false where email = '...';` An open session then ends after 15 minutes at most.
- No second factor and no company sign-in.
- Uploaded files are not checked for viruses.
- No limit on how much one person can upload.
- Files and database are not encrypted by the application. Use an encrypted disk.
- Whether participants agreed to a recording is not asked or stored.
