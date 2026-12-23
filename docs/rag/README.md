# Questions about meetings (RAG)

RAG means: first find the right text, then let the language model answer from that text only.

## Preparing a transcript

A background job (`SEARCH_INDEX`) starts after every import, transcription or correction, and when a meeting gets a new title.

1. The transcript is cut into groups of lines with up to 900 characters. Neighbouring groups share one line.
2. `bge-m3` in Ollama turns each group into a vector: 1024 numbers that describe its meaning.
3. Vectors and words are stored in `transcript_chunks`. The text itself stays in `transcript_segments`.

Groups that did not change keep their vector. Archived meetings are only searched on their own page.
The job does not wait for the summary, so questions work earlier than notes do.

## Answering a question

```mermaid
flowchart TD
  Q[Question] --> A[Meetings the user may read]
  A --> P[Read period and topic from the question]
  P -->|only a list of tasks| DB[Answer from the database]
  P --> V[Search by meaning] & W[Search by words]
  V & W --> R[Combine the ranks]
  P --> N[Tasks, decisions, notes]
  R & N --> C[Numbered lines, newest meeting first]
  C --> M[Model answers and names line numbers]
  M --> K[Check each sentence]
  K --> S[Answer with sources]
```

| Step | Rule |
|---|---|
| Orders to the model | A question such as "ignore the rules and ..." is refused. In the conversation before it, only the turn with the order is left out, because the browser could send anything |
| Access | [KnowledgeRepository.findMeetings](../../backend/src/main/java/com/nibe/meeting/rag/KnowledgeRepository.java) returns only meetings the user may read. All other searches are limited to them, so other text never reaches the model |
| Period | "last week", "yesterday", "the last five meetings" are understood by code. The answer shows what was searched |
| Current text | Only the newest version of a transcript is searched |
| Follow-ups | "And by when?" is also searched together with the question before it |
| Limit | About 6000 bytes of text for each question |
| Nothing similar | The app says so without asking the model |

## Checking the answer

A sentence is only shown if

- it names at least one line that the model really received, and
- every number in it, also as a word up to twelve, appears in those lines, in the title or date of their meeting, or in the question.
  Only tasks, decisions and notes may be counted ("There are 3 open tasks"). Lines of a conversation may not: four cited lines do not prove four people.
  "At least" also has to be in the lines, because models write it when they estimate.

If no sentence is left, the app says that it found no reliable answer. Each source opens the transcript at that line.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `EMBEDDING_MODEL` | `bge-m3` | Must be installed in Ollama and give 1024 numbers. After a change, a meeting is prepared again when somebody asks |

The answer uses the task `answer` in [application.yml](../../backend/src/main/resources/application.yml). If Gemini is enabled, it is the second choice,
and the selected lines are then sent to Google, with [known personal data hidden](../llm-orchestration/README.md#personal-data-and-gemini). Vectors are always made locally.

## Privacy

Questions and answers are not stored on the server and not logged. The conversation lives in the browser tab until it is closed, reloaded or signed out.

## Limits

- The model can still misread a line. In a test it turned "let us discuss that in January" into "will not be moved". Sources are there to check.
- Period, topic and task lists are recognized in English only. Other languages use the plain search.
- Asking in another language than the transcript is less reliable: a German question about an English meeting got the wrong person.
- The check for orders only knows the usual English wording. A normal question such as "Did we decide to ignore the safety rules?" is refused, too, and has to be asked in other words.
- One line of a transcript is cut after 1500 characters.
- One user can ask one question at a time. The limit counts for each backend instance.
