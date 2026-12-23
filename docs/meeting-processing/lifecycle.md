# After the notes: corrections, versions, archive, deletion

## What is processed again

| Event | Search index | Notes |
|---|---|---|
| Transcript corrected or an earlier version restored | Changed groups of lines | When a user chooses **Update notes**: changed parts |
| Another transcript uploaded or recording transcribed | Changed groups of lines | Automatically: changed parts |
| Text uploaded or saved that is the same as before | Nothing, no new version | Nothing |
| Meeting renamed | All groups, because the title is part of them | Nothing |
| **Write again** without a change in the transcript | Nothing | Everything: the user wants a new attempt |
| Meeting archived, file deleted | Nothing | Nothing |

Other meetings are never processed again.

## How unchanged parts are recognized

- **Search index:** each vector is stored with a fingerprint (SHA-256) of its text. The same text with the same model keeps its vector.
- **Notes:** each answer of the language model is stored with a fingerprint of the complete request: text, task, answer form and configured models.
  If any of them changes, the model is asked again. The checks in code always run again on the current transcript.
- Fingerprints and vectors of text that is no longer in the transcript are deleted.

This also helps after a crash: a job that starts again skips the steps that were already answered.

### Where the transcript is cut

If parts were simply filled up to 15,000 bytes, one removed line would move every later cut.
Therefore the text itself decides: between 12,000 and 15,000 bytes, the line with the lowest hash ends the part.

Simulated with 1,000 lines (7 to 8 parts), average number of parts to process again:

| Change | Filled up | Cut by the text |
|---|---|---|
| Letter removed | 1.0 | 1.0 |
| Line replaced | 2.2 | 1.2 |
| Line removed | 2.7 | 1.0 |

The search index needs no such rule: after a removed line, about 4 of 135 groups change.

## Versions

- A transcript version never changes. A correction and a restored version are both added as the newest version, so nothing is lost.
- The history shows who made a version, when, from which file, and the changed lines.
- Lines are compared by their text. A line with a new speaker counts as "Speaker changed", not as removed and added.
- With more than 2,000 differences the whole text is shown as replaced.
- Every summary names the transcript version it was written from.

## Archive

Only the owner can archive a meeting, because it affects everybody who can see it. An archived meeting

- is missing from the normal list and from questions about all meetings, including "my open tasks",
- can still be opened, changed and asked about on its own page,
- can be moved back at any time.

## Deletion

| Deleted | Who | What goes | What stays |
|---|---|---|---|
| File | Owner, or the editor who uploaded it | The file and its unfinished processing | Transcript, notes |
| Meeting | Owner | Files, transcripts, vectors, notes, stored model answers | Audit entry and token counts, without content |

Database rows are deleted first and the stored file after that. If the server stops between the two, the file remains on the disk
without an entry in the app. Backups are not changed by a deletion.

## Limits

- A meeting of up to about 15 minutes (roughly 900 bytes of text per minute) is usually a single part. Any correction then processes all of its notes again.
- Renaming a speaker in many lines changes many parts, because the names are part of the text.
- A single transcript version cannot be deleted. If a wrong transcript must disappear completely, delete the meeting.
