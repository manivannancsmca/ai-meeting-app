# Phase 4: Summary, action items and decisions

**Result:** after a transcript is ready, the app writes a summary, action items and decisions. Each entry shows the line it came from.
People can correct, confirm, add and remove entries.

## Built in this order

1. **Experiment** with the installed models, using a meeting full of traps. The results decided which rules belong in code.
2. **Tables.** [V4__summaries_actions_decisions_llm.sql](../../backend/src/main/resources/db/migration/V4__summaries_actions_decisions_llm.sql)
3. **Model access** (`llm`). See [Language models](../llm-orchestration/README.md).
4. **Notes and their checks** (`insight`). See [Summary, action items and decisions](../meeting-processing/README.md).
5. **Screens**, then runs with the real model, corrections, and a second meeting that had not been used before.

## Overview

```mermaid
sequenceDiagram
  participant W as Job worker
  participant G as InsightGenerator
  participant O as LlmOrchestrator
  participant M as Ollama
  participant D as PostgreSQL
  W->>G: Transcript, participants, date
  loop each part: notes, action items, decisions
    G->>O: Task and numbered lines
    O->>M: Prompt and JSON form
    M-->>O: Entries with line numbers
    G->>G: Check against the transcript
  end
  G->>O: Checked entries: write the overview
  W->>D: Save, keep what people changed
```

## Decisions and their reasons

| Decision | Reason |
|---|---|
| Three small questions instead of one big one | Each task has its own rules, and smaller answers fail less often |
| The model returns line numbers, not quotes | A number can be checked with certainty |
| Notes are written in their own job lane | They do not block transcription or imports |
| Models and prices are in the configuration, not in tables | They change with a deployment, not by users. Only usage is stored in the database |
| A correction does not start new notes automatically | It takes minutes, and corrections often come in series |
| Changing only the status does not confirm an uncertain name | Nobody should confirm something by accident |

## Read the code in this order

1. [action-items.txt](../../backend/src/main/resources/llm/action-items.txt)
2. [InsightGenerator.java](../../backend/src/main/java/com/nibe/meeting/insight/InsightGenerator.java)
3. [Evidence.java](../../backend/src/main/java/com/nibe/meeting/insight/Evidence.java) and its [test](../../backend/src/test/java/com/nibe/meeting/insight/EvidenceTest.java)
4. [LlmOrchestrator.java](../../backend/src/main/java/com/nibe/meeting/llm/LlmOrchestrator.java)
5. [SummaryService.java](../../backend/src/main/java/com/nibe/meeting/insight/SummaryService.java)
6. [SummaryPanel.jsx](../../frontend/src/components/SummaryPanel.jsx) and [ActionItemsPanel.jsx](../../frontend/src/components/ActionItemsPanel.jsx)

## Measured

`llama3.1:8b` without a graphics card. Another project was also using Ollama during some of the runs, so times may be shorter on an idle computer.

| Meeting | Time | Result |
|---|---|---|
| Short sprint meeting | 288 s and 311 s | The release agreed several lines later stayed "Proposed" |
| Short office meeting, not used before | 200 s | All 3 tasks with the right person and date; one rejected proposal was missed |
| Long meeting, about 20 minutes of talk (9,000 bytes) | 861 s | Useful tasks, weak decisions (see below) |

The long meeting used at most 2,619 input tokens in one request. The model window is 8,192 tokens, of which 1,800 are kept for the answer.

What went wrong in the long meeting:

- All 8 decisions were marked "Proposed", even "we go with the harbour building" and "we will not buy it".
- The release on 11 January, which was agreed, appeared in the summary but not in the decisions.
- Three tasks or open topics were also listed as decisions.
- One task pointed to the wrong line, and one had the date of a condition as its due date.

Smaller transcript parts may help. This was tested in phase 8, and they do: see [Evaluation](../testing/evaluation.md).

## Limits to know

- Writing notes is slow without a graphics card. See the measurements above.
- Without Ollama, notes wait. Since phase 8 this project can start its own, see the [README](../../README.md#language-models).
- Check the decisions of long meetings by hand. The local model is often too careful or misses one.
- Model availability can be seen on the dashboards, see [Monitoring](../observability/README.md).
- See also the limits in the two topic documents.
