# Phase 8: Quality and production

**Result:** the quality of the AI is measured with example meetings, the application is protected against password guessing, and it can run on a server with HTTPS and backups.

## Try it

```powershell
powershell -ExecutionPolicy Bypass -File scripts/setup.ps1
docker compose --profile app up -d --build
```

1. **Login limit:** sign out and type a wrong password six times. The page says how long to wait. The limit is only for this account from this computer.
2. **Backup:** `docker compose run --rm backup`, then look into the folder `backups`.
3. **Evaluation:** `node evaluation/run.mjs --only coffee`. It needs a few minutes. Close other programs that use Ollama first.

## Built in this order

1. **Evaluation:** six meetings with known results, and a script that compares. See [Evaluation](../testing/evaluation.md).
2. **Login limit:** counters in the database, [V7__login_attempts.sql](../../backend/src/main/resources/db/migration/V7__login_attempts.sql).
3. **Hardening:** security headers, containers without administrator rights, API documentation off by default, registration can be switched off. See [Security](../security/README.md).
4. **Server:** HTTPS, backup and restore, tried in a separate copy. See [Run it on a server](../deployment/README.md).
5. **Documents** for all topics of the requirement.

## What the evaluation changed

| All six meetings | Before | After |
|---|---|---|
| Tasks found | 79% | 100% |
| Decisions found | 71% | 88% |

Questions were answered correctly in all 25 cases. In a later repetition on a busy computer, 4 of 25 ended with an error, see the evaluation. Decisions still need a look by a person, because the model lists too many. Details and limits: [Evaluation](../testing/evaluation.md).

## Decisions and their reasons

| Decision | Reason |
|---|---|
| The strict login limit is for account **and** address | With a limit for the account alone, anybody could lock out a colleague |
| Counted before the password is checked | Many attempts at the same time would otherwise all get through |
| Counters in PostgreSQL, not in memory or Redis | Works with several backend copies and needs no new service |
| The evaluation is not part of the tests | It takes long and its results vary. Tests must be fast and always give the same result |
| Words are compared, no second model judges | Easy to understand and to repeat. A small local model is not a reliable judge |
| Production is an addition to the same Compose file | Development and server cannot drift apart |
| A backup is one script without new tools | Restoring must be simple when something is broken |
| Old recordings are not deleted automatically | The company has to decide how long to keep them |

## Read the code in this order

1. [LoginLimiter.java](../../backend/src/main/java/com/nibe/meeting/auth/LoginLimiter.java) and its [test](../../backend/src/test/java/com/nibe/meeting/auth/LoginLimitIT.java)
2. [nginx.conf](../../frontend/nginx.conf)
3. [docker-compose.prod.yml](../../docker-compose.prod.yml) and [Caddyfile](../../deploy/Caddyfile)
4. [backup.sh](../../scripts/backup.sh)
5. [run.mjs](../../evaluation/run.mjs) and [score.mjs](../../evaluation/score.mjs)

## Checked in a separate copy

| Check | Result |
|---|---|
| Only the HTTPS container can be reached, HTTP is redirected | Yes |
| Faking the network address to avoid the login limit | Does not work |
| Backup, delete a meeting, restore | Meeting, transcript and file are back |
| Restore while the application is running | Refused |
| Old backups are deleted, other folders stay | Yes |

Not tried: a real domain with a public certificate, a Linux server, and a graphics card.

## Found on the way

- Using the backup without the production file replaced the running database container. The server guide therefore puts `COMPOSE_FILE` into `.env`, and the backup no longer touches that container.
- One test used the personal `.env` of the developer. Tests now set these values themselves.
- On the development computer, Docker stood still for minutes when several language models were loaded for two applications. 16 GB for Docker are not enough for that.
