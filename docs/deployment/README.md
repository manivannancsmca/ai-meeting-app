# Run it on a server

This describes one Linux server with Docker, which is enough for a team. What to change for more is [below](#more-than-one-server).

## What you need

- 8 or more processor cores, 32 GB of memory. **A graphics card with 8 GB or more is strongly recommended:** without one, a short meeting takes minutes and a question about one minute.
- An encrypted disk, large enough for recordings and backups.
- A domain name that points to the server. Ports 80 and 443 open, and no others except SSH.

## Install

```sh
git clone <your repository> ai-meeting && cd ai-meeting
cp .env.example .env && chmod 600 .env
mkdir -p data/files backups && sudo chown 999 data/files && chmod 700 data/files backups
```

Edit `.env`:

```sh
# Three different random values: openssl rand -hex 32
DB_PASSWORD=...
JWT_SECRET=...
GRAFANA_PASSWORD=...

# With these, every "docker compose" command uses the production setup
COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml
COMPOSE_PROFILES=app,monitoring,ollama
DOMAIN=meetings.example.com
OLLAMA_URL_FOR_DOCKER=http://ollama:11434
```

Start it, and download the language models once:

```sh
docker compose up -d --build
docker compose exec ollama ollama pull llama3.1:8b
docker compose exec ollama ollama pull bge-m3
```

Open `https://meetings.example.com`. The certificate is created by itself. For a graphics card, see the [Ollama guide](https://docs.ollama.com/docker).

**Always keep `COMPOSE_FILE` in `.env`.** Without it, a command would replace running containers with the local setup.

## What the production file changes

- HTTPS with automatic certificates ([Caddy](../../deploy/Caddyfile)). Only this container can be reached from outside.
- Cookies only over HTTPS, no API documentation.
- All containers start again after a crash or a restart of the server.

## Operate it

| Task | How |
|---|---|
| Backup | Every night, see [Backup and restore](backup.md) |
| Update | Make a backup. Then `git pull && docker compose up -d --build`. Database changes run by themselves |
| Go back | Database changes cannot be undone. Restore the backup and start the old version |
| Dashboards | They are not public. `ssh -L 3001:localhost:3001 server`, then open http://localhost:3001 |
| Problems | [Monitoring](../observability/README.md) |

During an update the site is away for about half a minute. Running jobs continue afterwards.

## Checklist before real use

- [ ] Secrets are random, and only administrators can read `.env`
- [ ] The disk is encrypted
- [ ] A backup was made, **copied to another place, and restored once as a test**
- [ ] Only ports 80, 443 and SSH are open
- [ ] Somebody receives alerts. They are only shown until you connect a receiver
- [ ] `REGISTRATION_ENABLED` is decided
- [ ] The [open security points](../security/README.md#not-included) are accepted or solved
- [ ] It is decided how long recordings are kept, and who deletes them
- [ ] Participants are told that they are recorded, according to your law
- [ ] The [quality](../testing/evaluation.md) is good enough for your kind of meetings, tested with your own examples

## Files and how long they are kept

Recordings are in `data/files`, outside of the containers. Only the backend can read them, and it only gives them out after an access check.
**Nothing is deleted automatically,** because the company has to decide this first. Until then, delete files or meetings in the application.
When it is decided, the right place is a daily job that calls the existing deletion in `FileService`.

## More than one server

Not built, because one server is enough for the start. The design is ready for it:

| Topic | What to do |
|---|---|
| Files | S3-compatible storage: private bucket, encryption, versioning off. Needs a second `FileStorage` class |
| Database | A managed PostgreSQL 18 with pgvector and point-in-time recovery |
| Backend | Several copies behind a load balancer. Sessions, jobs and login limits are in the database already |
| Background work | Each copy also runs jobs, one of each kind. The database makes sure that no job runs twice |
| Language and speech models | Own servers with graphics cards. Change `OLLAMA_URL_FOR_DOCKER` and `SPEECH_URL` |
| Secrets | A secret manager that sets the environment variables, instead of `.env` |

The limit of requests per minute to Gemini counts for each copy. Divide it by the number of copies.
