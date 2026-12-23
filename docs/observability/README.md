# Monitoring

Shows whether the application works, how long each step takes, what the language models use, and why something failed.
It is optional: without the monitoring containers, the application works the same.

```powershell
docker compose --profile app --profile monitoring up -d --build
```

| Page | Address | Use it for |
|---|---|---|
| Grafana | http://localhost:3001 | Dashboards and logs. User `admin`, password: `GRAFANA_PASSWORD` in `.env` |
| Prometheus | http://localhost:9091/alerts | Alerts |
| Jaeger | http://localhost:16687 | Traces: the steps of one request or job, with their times |

All pages can only be opened on this computer. Prometheus and Jaeger have no login, so do not publish their ports.

## How it works

```mermaid
flowchart LR
  P[Prometheus<br/>numbers, 15 days] -->|every 15 s| B[Backend]
  B -->|log lines| L[Loki<br/>logs, 7 days]
  B -->|steps and times| J[Jaeger<br/>newest 5000 traces]
  G[Grafana] --> P
  G --> L
  L -.link from a log line.-> J
```

Metrics and health are on port 8091 of the backend. Docker does not publish it, so they cannot be read from outside.

## Find the reason for a problem

1. Open the dashboard **Overview**. *Warnings and errors* is at the bottom.
2. Click a log line, then **Open trace**. Only lines that belong to a request or job have this link.
3. The trace shows which step was slow or failed.
4. To see all log lines of a trace: Grafana, **Explore**, Loki, `{service_name="meeting-backend"} | trace_id="..."`

Only the backend sends its log to Loki. For the others, use for example `docker compose logs speech`.

## Where each number of the requirement is

The names are for your own queries. All of these are on the dashboard **AI processing**, unless noted.

| Required | Metric | Note |
|---|---|---|
| Meetings uploaded | `meetings_stored`, `files_uploaded_total` | Dashboard Overview |
| Audio and video processing | `speech_preparation_seconds` | Reading the file and converting its sound |
| Transcription duration | `speech_recognition_seconds`, `speech_recorded_seconds_total` | The dashboard shows the speed |
| Transcription failures | `background_job_seconds_count{type="transcription"}` | `outcome` is `failed`, or `rejected` for an unusable file |
| Summary duration, action item and decision status | `background_job_seconds{type="meeting_notes"}`, `llm_call_seconds{task=...}` | Tasks: `meeting_notes`, `overview`, `action_items`, `decisions` |
| Speaker diarization | None | The speech service does not recognise speakers |
| Indexed meetings and chunks | `rag_indexed_meetings`, `rag_indexed_chunks` | |
| Embedding duration | `llm_embedding_seconds` | |
| Retrieval latency, reranking | `rag_retrieval_seconds` | Ranking is a short calculation inside the search, so it has no time of its own |
| Search relevance | `rag_similarity`, `rag_questions_total` | An indication only. Real quality needs the evaluation data of phase 8 |
| Failed indexing jobs | `background_job_seconds_count{type="search_index",outcome="failed"}` | |
| Provider and model usage, latency, success | `llm_call_seconds` | Labels: `provider`, `model`, `task`, `outcome` |
| Tokens and cost | `llm_tokens_total`, `llm_cost_dollars_total` | Local models cost 0 |
| Retries and fallbacks | `llm_retries_total`, `llm_fallbacks_total` | |
| Model availability | `dependency_up`, `llm_circuit_open` | Gemini is not asked, because requests may cost money |

Counts for a period are calculated from samples, so small differences are normal. Exact token numbers and costs are in the table `llm_usage_logs`.

## Alerts

| Alert | Meaning |
|---|---|
| BackendDown | No answer for 2 minutes |
| DependencyDown | Speech service, Ollama or one of its models missing for 5 minutes |
| JobsFailing | A job failed for good in the last 15 minutes |
| JobsWaiting | A job has been waiting for more than an hour |
| ServerErrors | More than 5 server errors in 10 minutes |
| LanguageModelProblems | More than 30% of the requests to a model failed in 30 minutes, and more than 3 |
| DiskAlmostFull | Less than 10% free where files are stored |

Alerts are only shown. **Nobody gets a message yet.** For that, connect Prometheus to Alertmanager, or create contact points in Grafana, once it is decided who should be told.

## Privacy

Metrics, logs and traces never contain transcripts, questions, prompts, answers, passwords, names, email addresses or file names.

- Metric labels only have fixed values such as a model or a task. [MetricsIT](../../backend/src/test/java/com/nibe/meeting/monitoring/MetricsIT.java) checks this.
- Logs and traces do contain IDs of meetings and jobs, which are needed to find a problem.
- PostgreSQL adds the refused value to some errors, for example an email address. This is switched off with `logServerErrorDetail=false`.
- New code must log IDs, never content.

## Change something

| What | Where |
|---|---|
| Alerts | [alerts.yml](../../monitoring/alerts.yml), then `docker compose --profile monitoring restart prometheus` |
| Dashboards | Change it in Grafana, export it as JSON and replace the file in [dashboards/](../../monitoring/grafana/dashboards/). Grafana reads it within 30 seconds |
| How long logs are kept | `retention_period` in [loki.yml](../../monitoring/loki.yml) |
| How long metrics are kept | `prometheus` in [docker-compose.yml](../../docker-compose.yml) |
| Share of requests that are traced | `TRACE_SAMPLING` in `.env`, from 0 to 1. Now 1, which is right for few users |
| Other log or trace servers | `OTEL_EXPORTER_OTLP_LOGS_ENDPOINT`, `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` of the backend. Without them, nothing is sent |

`GRAFANA_PASSWORD` is only read at Grafana's first start. Later, change the password in Grafana.

## Add a measurement

Use an `Observation` for work with a duration. It gives a metric and a step in the trace. [OllamaEmbedder](../../backend/src/main/java/com/nibe/meeting/llm/OllamaEmbedder.java) is a short example.
Register it with [StartAtZero](../../backend/src/main/java/com/nibe/meeting/monitoring/StartAtZero.java), or the first event after a start is not counted.

## Limits

- Traces are kept in memory and are gone when Jaeger restarts.
- Failed exports are not logged, so that a stopped monitoring does not fill the log. If logs or traces are missing, check the container first.
- After a restart of the backend, counters begin at 0. Prometheus takes this into account.
