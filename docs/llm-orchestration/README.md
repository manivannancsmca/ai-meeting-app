# Language models

All calls to language models go through one class,
[LlmOrchestrator](../../backend/src/main/java/com/nibe/meeting/llm/LlmOrchestrator.java). Features name a task, never a model.

## What happens to a call

```mermaid
flowchart LR
  T[Task] --> R[Models of this task, best first]
  R --> C{Available?}
  C -->|limit reached or paused| N[Next model]
  C -->|yes| A[Ask, at most twice]
  A -->|valid JSON| OK[Answer]
  A -->|invalid or error| N
  N -->|none left| F[Wait and try later, or report the failure]
```

| Protection | Setting |
|---|---|
| Time limit | 15 minutes for one answer, because a computer without graphics card is slow |
| Second attempt | With more variation, so that the model does not repeat the same mistake |
| Circuit breaker | After repeated errors a model is not asked for one minute. Slow answers do not count as errors |
| Rate limit | Per model and minute, important for paid models |
| Token budget | Per user and day, see [below](#token-budget) |
| Personal data | Hidden from models outside of this computer, see [below](#personal-data-and-gemini) |
| Fixed form | The provider is given a JSON schema; the answer is checked again |
| Usage log | Table `llm_usage_logs`: user, task, model, tokens, time, estimated cost. Never prompts or answers |

If Ollama is not running, the job waits and the page says so. Nothing fails.

## Settings

Set these in `.env`, then run `docker compose --profile app up -d`.

| Setting | Default | Meaning |
|---|---|---|
| `OLLAMA_MODEL` | `llama3.1:8b` | Must be installed in Ollama |
| `EMBEDDING_MODEL` | `bge-m3` | Search model, see [Questions about meetings](../rag/README.md) |
| `OLLAMA_URL` | `http://localhost:11434` | For a backend that runs without Docker |
| `OLLAMA_URL_FOR_DOCKER` | `http://host.docker.internal:11434` | For the backend in Docker. `http://ollama:11434` for the [Ollama of this project](../../README.md#language-models) |
| `GEMINI_ENABLED` | `false` | **`true` sends meeting content to Google**, with [known names and numbers hidden](#personal-data-and-gemini). Clarify this with the business first |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | empty | Both are required when Gemini is enabled |
| `GEMINI_INPUT_PRICE`, `GEMINI_OUTPUT_PRICE` | 0 | US dollars for one million tokens, from Google's price list. Needed for the cost estimate |
| `DAILY_TOKENS_PER_USER` | 500000 | Tokens that one user can use in a day. `0`: no limit |

Which models are used for which task is configured under `app.llm.routes` in
[application.yml](../../backend/src/main/resources/application.yml). Gemini is the second choice, so it is only used when Ollama fails.
It has been tested against an imitation of Google's interface, not against the real service.

## Personal data and Gemini

Before a text goes to a model outside of this computer, personal data is replaced by words such as `PERSON_1`. The answer gets the
real values back before it is checked and shown. The local model still sees the original text.

| Hidden | Not hidden |
|---|---|
| Names of participants, speakers, the owner, and people entered at tasks and decisions. First and last name also on their own | **People who are only mentioned**, or whose name was spelled differently, such as "Sarah" for "Sara" |
| Email addresses | Addresses that somebody dictated, such as "ana at example dot com" |
| Phone, card, account and identity numbers, from 7 digits | Shorter numbers, and numbers spoken as words. Dates and normal amounts stay on purpose |
| | Postal addresses, names of companies, and **everything that is said about a person** |

So this makes less personal data leave the computer, but the text is **not anonymous**. The decision about `GEMINI_ENABLED` is still one for the business.

- Name the speakers and add the participants before the notes are written. Only known names can be hidden.
- A name in the text must begin with a capital letter. In languages without spaces between words, names are not found.
- The code is in [PersonalData.java](../../backend/src/main/java/com/nibe/meeting/llm/PersonalData.java). It cannot be switched off.

## Token budget

Each user can use 500,000 tokens in a day, input and output together. Change it with `DAILY_TOKENS_PER_USER` in `.env`; `0` means no limit.
For comparison: the notes of the 22-minute example meeting needed 17,000 tokens, and a question 1,000 on average.

| Question | Answer |
|---|---|
| Whose budget is used? | Questions: the person who asks. Notes: the person who uploaded the file, started the transcription or asked for new notes |
| When does a new day start? | At midnight UTC. The page shows it in the time zone of the user |
| Where do users see what is left? | Below the question box of Ask AI, updated after each answer |
| What happens to questions without budget? | Refused with status 429. The message says when the budget starts again. Lists of tasks still work, because they need no model |
| What happens to notes without budget? | They wait and continue where they stopped. Finished parts are not paid twice. If somebody else uploads a new transcript, the work continues with their budget |
| Is the limit exact? | No. It is checked before each request, so the last one can go over it |

Not counted: search vectors, speech to text, and requests that ended with an error, because the provider reports no numbers for them.

Who used how much today:

```sql
select u.email, sum(l.input_tokens + l.output_tokens) as tokens, sum(l.cost_usd) as dollars
from llm_usage_logs l join users u on u.id = l.user_id
where l.created_at >= date_trunc('day', now(), 'UTC') group by u.email order by tokens desc;
```

The code is in [TokenBudget.java](../../backend/src/main/java/com/nibe/meeting/llm/TokenBudget.java).

## Why one model for all tasks

Both installed models got the same short test meeting on 2026-12-22:

| | `llama3.1:8b` | `llama3.2:3b` |
|---|---|---|
| Action items | Found all, with some wrong names | Missed the dashboard task |
| Decisions | Found all, some with the wrong type | Found 1 |
| Next steps | Correct | Gave Ravi a task that nobody accepted |

The small model was faster but not reliable enough. One test meeting is not an evaluation. The quality of `llama3.1:8b` is measured [here](../testing/evaluation.md).

## Prompts

Prompts and answer forms are plain files in [resources/llm](../../backend/src/main/resources/llm/).
The transcript comes first and the task last, so Ollama can reuse its work on the transcript for the next task.
