# AI Meeting Notes and Knowledge Assistant

Turns meeting recordings and transcripts into summaries, action items, decisions and answers.

- Design and roadmap: [PROJECT_DEVELOPMENT_REQUIREMENTS.md](PROJECT_DEVELOPMENT_REQUIREMENTS.md)
- How each phase was built: [docs/phases/](docs/phases/)
- By topic: [architecture](docs/architecture/README.md), [database](docs/database/README.md), [API](docs/api/README.md), [speech to text](docs/speech-to-text/README.md), [meeting notes](docs/meeting-processing/README.md), [questions](docs/rag/README.md), [language models](docs/llm-orchestration/README.md), [security](docs/security/README.md), [monitoring](docs/observability/README.md), [server and backup](docs/deployment/README.md), [tests](docs/testing/README.md)

## Folders

| Path | Content |
|---|---|
| `backend/` | Java 25, Spring Boot |
| `frontend/` | React, Vite, Tailwind CSS |
| `speech/` | Python, Faster-Whisper: turns recordings into text |
| `data/` | Uploaded files (created on first upload, not committed) |
| `docs/` | Documentation |
| `monitoring/` | Configuration of dashboards, alerts and logs |
| `evaluation/` | Example meetings and a script that measure the quality of the AI |
| `deploy/` | HTTPS configuration for a server |
| `scripts/` | Setup and backup scripts |
| `docker-compose.yml` | All services |
| `docker-compose.prod.yml` | Additions for a server |
| `.env` | All local settings and secrets (created by the setup script, not committed) |

## Run everything with Docker

Run from this folder in PowerShell. Docker Desktop must be running.

```powershell
powershell -ExecutionPolicy Bypass -File scripts/setup.ps1
docker compose --profile app up -d --build
```

The first start downloads the speech model (about 500 MB). Until it is ready, recordings wait.

### Language models

Summaries and questions need [Ollama](https://ollama.com) with the models `llama3.1:8b` and `bge-m3`. Without it, notes wait, questions get an error message, and everything else works. There are two ways:

- **An Ollama that you already have** at `localhost:11434`: nothing to do, if it has both models.
- **The one of this project.** Add this line to `.env`, start it, and download the models once (6 GB):

  ```
  OLLAMA_URL_FOR_DOCKER=http://ollama:11434
  ```

  ```powershell
  docker compose --profile app --profile ollama up -d
  docker compose --profile ollama exec ollama ollama pull llama3.1:8b
  docker compose --profile ollama exec ollama ollama pull bge-m3
  ```

It needs about 8 GB of memory. Do not run two of them at the same time.

### If a port is already in use

Change `BACKEND_PORT`, `FRONTEND_PORT` or `DB_PORT` in `.env` and start again.

### Open it

Open http://localhost:5174. API documentation: http://localhost:8090/swagger-ui.html

After an update of the project, run both commands again. The setup script keeps your settings and adds new ones.

To see dashboards, logs and alerts at http://localhost:3001, also start the [monitoring](docs/observability/README.md):

```powershell
docker compose --profile app --profile monitoring up -d --build
```

## Run for development

Needs Java 25, Maven and Node 24. First stop the Docker copies, because they use the same ports:

```powershell
docker compose --profile app stop backend frontend
docker compose up -d
```

Then use one terminal for each:

```powershell
cd backend; mvn spring-boot:run
cd frontend; npm install; npm run dev
```

## Test

```powershell
cd backend; mvn verify
cd frontend; npm test
docker build --target test speech
```

Backend tests start their own temporary PostgreSQL in Docker. They never touch your data. More: [Tests](docs/testing/README.md)

## Clean up

```powershell
docker compose --profile app --profile monitoring down
docker compose --profile app --profile monitoring down -v
```

The first command stops the application and keeps the data. **The second also deletes the database permanently**, the downloaded speech model and the monitoring data.
Uploaded files are in `data/files`. After deleting the database, delete that folder too.
