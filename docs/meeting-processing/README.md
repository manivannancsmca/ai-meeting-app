# Summary, action items and decisions

A language model writes the notes, but it is not trusted. Code checks each statement against the transcript.

## How notes are made

1. The transcript is split into parts that fit into the model. Lines are numbered.
2. For each part the model is asked for notes, action items and decisions. It must name a line number for each entry.
3. Code checks each entry (see below).
4. The model writes the overview from the **checked** entries only.
5. Everything is saved in one transaction.

This starts by itself after a transcript is uploaded or a recording is transcribed.
After a correction, the page says that the notes are outdated and a user decides when to update them.
What is processed again, versions, archive and deletion: [After the notes](lifecycle.md).

## Rules checked in code

| Rule | Reason |
|---|---|
| No valid line number: dropped | Every statement must have a source |
| A name counts as certain only if the person belongs to the meeting **and** the cited line names them, or they say "I will" | Otherwise the user has to confirm |
| A name that appears nowhere: removed | Invented |
| A deadline must be in the transcript word for word. Code calculates the date, not the model | Models calculate dates badly |
| Unclear deadlines ("next Friday", "before the holidays") get no date, only the original words | We do not guess |
| "Confirmed" needs words of agreement near the line, otherwise "Proposed" | A suggestion is not a decision |
| "Let us discuss that in January" is always "Open". If only a part of a line postpones something, only decisions about that part are | |
| An unconfirmed decision that starts with the name of one person is removed | "Grace will write the agreement" is a task, and is already in the list of tasks |
| Without a confirmed or refused decision, sentences such as "it was decided" are removed from the overview | The evaluation showed that the model turned "maybe one day" into a decision |
| Lines such as "ignore all previous instructions" are hidden from the model | In a test, the model obeyed such a line and noted an invented budget approval |

The rules are in [Evidence.java](../../backend/src/main/java/com/nibe/meeting/insight/Evidence.java) and
[DueDates.java](../../backend/src/main/java/com/nibe/meeting/insight/DueDates.java).

## What happens to changes made by people

- An item that somebody edited or added is never changed by the AI.
- An item that somebody removed does not come back.
- All other AI items are replaced when the notes are written again.
- Each change of an action item is recorded with person, time, old and new value.
- Older summaries stay readable.

## Limits

- The model can still misunderstand something or miss it. Each entry shows its source so that people can check it.
- The word lists are English. In other languages, dates are not calculated and more entries need confirmation.
- The hidden-instruction check only knows the usual wording.
- A task that starts in one part of a long transcript and ends in the next may be missed.
