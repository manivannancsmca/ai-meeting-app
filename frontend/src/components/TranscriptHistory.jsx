import { ArrowLeft, RotateCcw } from 'lucide-react'
import { useState } from 'react'
import { getTranscriptChanges, listTranscriptVersions, restoreTranscript } from '../api/meetings.js'
import { useLoad } from '../hooks/useLoad.js'
import { formatDateTime, formatTime } from '../utils/format.js'
import { describeVersion, withContext } from '../utils/history.js'
import ErrorMessage from './ErrorMessage.jsx'

/** All versions of the transcript, and what each one changed. */
export default function TranscriptHistory({ meetingId, current, canEdit, onRestored, onClose }) {
  const [selected, setSelected] = useState(current)
  const [showAll, setShowAll] = useState(false)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const versions = useLoad(() => listTranscriptVersions(meetingId), [meetingId, current])
  const changes = useLoad(() => getTranscriptChanges(meetingId, selected), [meetingId, selected])
  // While another version is loading, the old text must not stand under the new heading.
  const lines = changes.data?.versionNumber === selected ? changes.data.lines : null
  const changed = lines?.filter((line) => line.change).length

  async function restore() {
    setError(null)
    setBusy(true)
    try {
      await restoreTranscript(meetingId, selected)
      await onRestored()
    } catch (e) {
      setError(e)
      setBusy(false)
    }
  }

  return (
    <div className="space-y-5">
      <button type="button" onClick={onClose} className="flex items-center gap-2 text-sm font-medium text-brand-600 hover:underline">
        <ArrowLeft className="size-4" aria-hidden="true" /> Back to the transcript
      </button>
      <ErrorMessage error={error ?? versions.error ?? changes.error} />
      <ul aria-label="Versions" className="divide-y divide-slate-200 rounded-2xl border border-slate-200">
        {versions.data?.map((version) => (
          <li key={version.versionNumber}>
            <button
              type="button"
              aria-pressed={version.versionNumber === selected}
              onClick={() => setSelected(version.versionNumber)}
              className={`w-full px-4 py-3 text-left first:rounded-2xl ${version.versionNumber === selected ? 'bg-brand-50' : 'hover:bg-slate-50'}`}
            >
              <span className="block font-medium">
                Version {version.versionNumber}{version.versionNumber === current && ' (current)'}
              </span>
              <span className="block text-sm wrap-anywhere text-slate-500">
                {describeVersion(version)} · {formatDateTime(version.createdAt)}
              </span>
            </button>
          </li>
        ))}
      </ul>

      <section aria-label={`Version ${selected}`}>
        <div className="mb-4 flex flex-wrap items-center gap-3">
          <h2 className="mr-auto text-lg font-medium">{selected === 1 ? 'Version 1' : `Changes in version ${selected}`}</h2>
          {selected > 1 && changed > 0 && (
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={showAll} onChange={(e) => setShowAll(e.target.checked)} className="accent-brand-600" />
              Show the whole text
            </label>
          )}
          {canEdit && selected !== current && (
            <button type="button" onClick={restore} disabled={busy} className="flex items-center gap-2 rounded-xl border border-slate-200 px-3 py-2 text-sm font-medium hover:bg-slate-50">
              <RotateCcw className="size-4" aria-hidden="true" /> {busy ? 'Restoring…' : 'Restore this version'}
            </button>
          )}
        </div>
        {!lines && !changes.error && <p className="text-slate-500">Loading…</p>}
        {lines && selected > 1 && changed === 0 && <p className="mb-4 text-slate-500">The text and the speakers are the same as in the version before.</p>}
        {lines && <Lines lines={showAll || changed === 0 ? lines : withContext(lines)} />}
      </section>
    </div>
  )
}

const STYLES = {
  ADDED: ['Added', 'bg-green-50 text-green-900'],
  REMOVED: ['Removed', 'bg-red-50 text-red-900 line-through'],
  SPEAKER: ['Speaker changed', 'bg-amber-50 text-amber-900'],
}

function Lines({ lines }) {
  return (
    <ol className="space-y-2">
      {lines.map((line, i) => {
        if (line.skipped) return <li key={i} className="py-1 text-center text-sm text-slate-500">{line.skipped} unchanged {line.skipped === 1 ? 'line' : 'lines'}</li>
        const [label, style] = STYLES[line.change] ?? [null, '']
        return (
          <li key={i} className={`rounded-xl px-3 py-2 ${style}`}>
            {label && <span className="mb-0.5 inline-block text-xs font-medium no-underline">{label}</span>}
            <p className="wrap-break-word">
              <span className="font-medium">
                {line.change === 'SPEAKER' && <><s>{line.oldSpeaker ?? 'Unknown speaker'}</s> </>}
                {line.speaker ?? 'Unknown speaker'}
              </span>
              {line.startMs !== null && <span className="text-sm opacity-70"> {formatTime(line.startMs)}</span>}
              : {line.text}
            </p>
          </li>
        )
      })}
    </ol>
  )
}
