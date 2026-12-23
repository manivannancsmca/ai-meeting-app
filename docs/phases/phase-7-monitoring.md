# Phase 7: Monitoring

**Result:** two dashboards show whether the application works and what the AI part does. Alerts name problems, and each log line leads to the steps behind it.

## Try it

```powershell
powershell -ExecutionPolicy Bypass -File scripts/setup.ps1
docker compose --profile app --profile monitoring up -d --build
```

The first command adds the new settings to your `.env` and keeps all existing values.

1. Open http://localhost:3001 and sign in as `admin`. The password is `GRAFANA_PASSWORD` in `.env`.
2. **Overview** answers: is everything working?
3. Upload a recording in the application, then open **AI processing** (button at the top left). Choose *Last 15 minutes*.
4. Open **Explore**, choose Loki, enter `{service_name="meeting-backend"} |= "Job"`, open a line and click **Open trace**.

To stop only the monitoring: `docker compose --profile monitoring stop grafana prometheus loki jaeger`

## Built in this order

1. **Measurements in the backend:** jobs, language models, search, speech, uploads, stored numbers, and whether other services are available.
2. **Containers:** Prometheus, Loki, Jaeger and Grafana with their configuration in [monitoring/](../../monitoring/).
3. **Dashboards and alerts,** checked with real recordings, questions and models.

Details, metric names and alerts: [Monitoring](../observability/README.md).

## Decisions and their reasons

| Decision | Reason |
|---|---|
| Monitoring is a separate Docker profile | It needs memory, and the application works without it |
| The backend sends its logs itself | The usual collector needs access to Docker, which means control over all containers of the computer |
| One `Observation` per step | Gives the metric and the trace together, so they always match |
| Metrics on their own port, not published | They must not be readable from outside |
| Stored and waiting numbers come from the database | They stay correct after a restart |
| Counters start at 0 | Prometheus would otherwise miss the first failure after a start |
| Grafana opens traces in Jaeger | Grafana's own Jaeger connector does not work with this Jaeger version |
| Alerts are only shown | Who should be told, and how, is not decided |

## Read the code in this order

1. [JobWorker.java](../../backend/src/main/java/com/nibe/meeting/job/JobWorker.java), method `run`
2. [LlmOrchestrator.java](../../backend/src/main/java/com/nibe/meeting/llm/LlmOrchestrator.java), method `observe`
3. [monitoring/](../../backend/src/main/java/com/nibe/meeting/monitoring/): stored numbers, availability, log export
4. `management` in [application.yml](../../backend/src/main/resources/application.yml)
5. [alerts.yml](../../monitoring/alerts.yml)
6. [MetricsIT.java](../../backend/src/test/java/com/nibe/meeting/monitoring/MetricsIT.java)

## Also repaired

- **Starting the backend without Docker failed since phase 2,** because Spring refused the folder `../data/files`.
- The backend container had no memory limit and could have used 12 GB. It now has 2 GB.
