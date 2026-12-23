import { Trash2, Undo2 } from 'lucide-react'
import { useEffect, useId, useState } from 'react'
import { useBlocker } from 'react-router'
import { editTranscript } from '../api/meetings.js'
import { change, isNumbered, SCOPES, setSpeaker, toEdits } from '../utils/transcriptEdit.js'
import Button from './Button.jsx'
import Dialog from './Dialog.jsx'
import ErrorMessage from './ErrorMessage.jsx'
import TextField from './TextField.jsx'
import { SegmentTime } from './TranscriptPanel.jsx'

/** Corrects text and speakers. Nothing is stored until Save, which creates one new version. */
export default function TranscriptEditor({ meeting, transcript, onSeek, onCancel, onSaved }) {
  const [draft, setDraft] = useState(transcript.segments)
  const [speakerIndex, setSpeakerIndex] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const edits = toEdits(transcript.segments, draft)
  const changed = edits.length > 0

  // Ask before unsaved corrections are lost: first for links inside the app, then for closing the page.
  // Opening a source in the same meeting stays on this page, so nothing is lost.
  const blocker = useBlocker(({ currentLocation, nextLocation }) => changed && currentLocation.pathname !== nextLocation.pathname)
  useEffect(() => {
    if (!changed) return
    const warn = (event) => event.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [changed])

  async function save() {
    if (edits.some((edit) => edit.text === '')) {
      setError(new Error('A line cannot be empty. Remove it instead.'))
      return
    }
    setBusy(true)
    setError(null)
    try {
      await editTranscript(meeting.id, { baseVersion: transcript.versionNumber, edits })
      await onSaved()
    } catch (e) {
      setError(e)
      setBusy(false)
    }
  }

  return (
    <>
      <div className="sticky top-0 z-10 mb-5 space-y-3 border-b border-slate-200 bg-white py-3">
        <div className="flex flex-wrap items-center gap-3">
          <p className="min-w-0 flex-1 basis-48 text-sm text-slate-500">
            Correct the text, or click a speaker to name them. {changed && `${edits.length} changed.`}
          </p>
          <button type="button" onClick={onCancel} disabled={busy} className="rounded-xl px-3 py-2.5 font-medium hover:bg-slate-100">
            {changed ? 'Discard' : 'Cancel'}
          </button>
          <Button onClick={save} disabled={busy || !changed}>{busy ? 'Saving…' : 'Save'}</Button>
        </div>
        <ErrorMessage error={error} />
      </div>
      <ol className="space-y-5">
        {draft.map((segment, i) => (
          <li key={segment.id} className={segment.removed ? 'opacity-50' : ''}>
            <div className="mb-1 flex items-center gap-2 text-sm">
              <button
                type="button"
                disabled={segment.removed}
                onClick={() => setSpeakerIndex(i)}
                aria-label={`Change speaker ${segment.speaker ?? 'Unknown speaker'}`}
                className="rounded-lg border border-dashed border-slate-300 px-2 py-0.5 font-medium hover:bg-slate-50"
              >
                {segment.speaker ?? 'Unknown speaker'}
              </button>
              <SegmentTime segment={segment} onSeek={onSeek} />
              <button
                type="button"
                onClick={() => setDraft(change(draft, i, { removed: !segment.removed }))}
                aria-label={segment.removed ? 'Restore line' : 'Remove line'}
                className="ml-auto rounded-lg p-1.5 text-slate-500 hover:bg-slate-100"
              >
                {segment.removed ? <Undo2 className="size-4" /> : <Trash2 className="size-4" />}
              </button>
            </div>
            {segment.removed ? (
              <p className="line-through">{segment.text}</p>
            ) : (
              <textarea
                value={segment.text}
                aria-label="Text of this line"
                maxLength={20000}
                rows={1}
                onChange={(e) => setDraft(change(draft, i, { text: e.target.value }))}
                className="field-sizing-content min-h-11 w-full rounded-xl border border-slate-200 px-3 py-2 leading-relaxed outline-brand-600"
              />
            )}
          </li>
        ))}
      </ol>
      {blocker.state === 'blocked' && (
        <Dialog title="Leave without saving?" onClose={() => blocker.reset()}>
          <p className="mb-5 text-slate-600">Your corrections of this transcript are not saved yet.</p>
          <Button onClick={() => blocker.proceed()} className="bg-red-600 hover:bg-red-700">Leave and discard</Button>
        </Dialog>
      )}
      {speakerIndex !== null && (
        <SpeakerDialog
          current={draft[speakerIndex].speaker}
          suggestions={[...new Set([...draft.map((s) => s.speaker), ...meeting.participants.map((p) => p.displayName)])].filter(Boolean)}
          onClose={() => setSpeakerIndex(null)}
          onChoose={(name, scope) => {
            setDraft(setSpeaker(draft, speakerIndex, name, scope))
            setSpeakerIndex(null)
          }}
        />
      )}
    </>
  )
}

function SpeakerDialog({ current, suggestions, onChoose, onClose }) {
  const listId = useId()
  function handleSubmit(event) {
    event.preventDefault()
    const { name, scope } = Object.fromEntries(new FormData(event.currentTarget))
    onChoose(name, scope)
  }
  return (
    <Dialog title="Who is speaking?" onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <TextField label="Speaker" name="name" list={listId} maxLength={100} defaultValue={current ?? ''} onFocus={(e) => e.target.select()} autoComplete="off" hint="Leave it empty if you do not know" />
        <datalist id={listId}>
          {suggestions.map((name) => <option key={name} value={name} />)}
        </datalist>
        <fieldset className="space-y-2">
          <legend className="mb-1.5 text-sm font-medium">Change</legend>
          {SCOPES.map(([value, label]) => (
            <label key={value} className="flex items-center gap-2">
              <input type="radio" name="scope" value={value} defaultChecked={value === (isNumbered(current) ? 'all' : 'onwards')} className="accent-brand-600" />
              {label}
            </label>
          ))}
        </fieldset>
        <Button type="submit" className="w-full">Apply</Button>
      </form>
    </Dialog>
  )
}
