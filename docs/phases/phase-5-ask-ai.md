# Phase 5: Ask questions about meetings

**Result:** users ask questions about one meeting or about all their meetings. Each sentence of the answer has a source that opens the transcript at the right line.

## Try it

1. Open a meeting. The **Ask AI** panel is on the right (below the notes on small screens).
2. Or choose **Ask AI** in the menu to search all meetings.
3. Ask, for example, "Which payment provider did we choose and why?", then "And who decided it?".
4. Click a source.

## Built in this order

1. **Experiment** with the installed models (see below).
2. **Search index.** [V5__search_index.sql](../../backend/src/main/resources/db/migration/V5__search_index.sql). Existing transcripts are prepared automatically.
3. **Search and answer** (package `rag`). See [Questions about meetings](../rag/README.md).
4. **Screens**, then the example questions of the requirement with the real model.

## What the experiment decided

| Test | Result | Decision |
|---|---|---|
| Groups of 700 or 1400 characters | Small groups were ranked better | 900 characters |
| Similarity of unrelated questions | "Capital of France" 0.27, but "Tom's salary" 0.43, as high as real questions | A limit of 0.35 only removes clear cases; the model must also be able to say "not found" |
| `llama3.2:3b` and `llama3.1:8b` | The small one said "found" without an answer | `llama3.1:8b` |
| Letting a model rewrite follow-ups | Both left "And by when?" unchanged | No rewriting; search with the previous question as well |
| Date in the answer | One sentence named a line without that date | Numbers are checked in code |

## Decisions and their reasons

| Decision | Reason |
|---|---|
| Two searches | Meaning finds other wordings; words find names and numbers |
| Ranks are combined, no extra model for sorting | Good enough so far, and nothing more to run |
| No special index for vectors | 30,000 groups (about 1,000 meetings) were searched in 0.25 s. An approximate index could miss results behind the access filter |
| Task lists come from the database | Exact and immediate; the model had mixed up whose tasks they were |
| Conversations are not stored | No old answer can show content after access was removed |

## Read the code in this order

1. [AssistantService.java](../../backend/src/main/java/com/nibe/meeting/rag/AssistantService.java)
2. [KnowledgeRepository.java](../../backend/src/main/java/com/nibe/meeting/rag/KnowledgeRepository.java) and [SearchIndex.java](../../backend/src/main/java/com/nibe/meeting/rag/SearchIndex.java)
3. [QuestionPlan.java](../../backend/src/main/java/com/nibe/meeting/rag/QuestionPlan.java)
4. [AnswerCheck.java](../../backend/src/main/java/com/nibe/meeting/rag/AnswerCheck.java) and its [test](../../backend/src/test/java/com/nibe/meeting/rag/AnswerCheckTest.java)
5. [AssistantIT.java](../../backend/src/test/java/com/nibe/meeting/rag/AssistantIT.java), especially the access test
6. [AskPanel.jsx](../../frontend/src/components/AskPanel.jsx)

## Measured

Three short meetings, `llama3.1:8b` without a graphics card:

| Question | Time |
|---|---|
| Task list, or nothing similar | Under 1 s |
| Short answer | 10 to 71 s |
| Summary, comparison, several meetings | 70 to 113 s |

A question asked while notes are being written may have to wait for the current step of the notes, which can take minutes.

Of the 7 example questions in the requirement, 5 were answered correctly. Two were mostly right:

- "What did we discuss in last week's project meeting?" left out the second meeting of that week.
- "What issues were discussed across the last five meetings?" had one wrong sentence among 14: a postponed topic was called refused.

This is a first impression, not an evaluation; that follows in phase 8.

## Also repaired

- The warning about unsaved transcript corrections was invisible when another tab was open. The page then seemed to ignore clicks.
- The menu did not fit on phones.
