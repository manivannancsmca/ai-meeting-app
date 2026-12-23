import { History, Pencil } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { formatLanguage, formatTime } from '../utils/format.js'
import { isNumbered } from '../utils/transcriptEdit.js'
import TranscriptEditor from './TranscriptEditor.jsx'
import TranscriptHistory from './TranscriptHistory.jsx'

// Below this value the speech model was often wrong, so the reader is told to check the line.
const LOW_CONFIDENCE = 0.5

const ORIGINS = {
  IMPORT: 'Uploaded transcript',
  SPEECH: 'Automatic transcript, may contain mistakes',
  EDIT: 'Corrected transcript',
  RESTORE: 'Restored transcript',
}

/**
 * @param highlight id of the line to show, or null
 * @param onSeek    jumps to a time in the recording, or undefined when there is no recording
 */
export default function TranscriptPanel({ meeting, transcript, processing, highlight, canEdit, onSeek, onSaved }) {
  // The version being edited is kept, so that a newer one arriving meanwhile does not disturb the user.
  const [editing, setEditing] = useState(null)
  const [showHistory, setShowHistory] = useState(false)
  // A source asks for a line of the current text, so the history has to make room for it.
  const [shownHighlight, setShownHighlight] = useState(highlight)
  if (highlight !== shownHighlight) {
    setShownHighlight(highlight)
    if (highlight) setShowHistory(false)
  }
  const highlighted = useRef(null)
  const versionId = transcript?.versionNumber
  useEffect(() => {
    highlighted.current?.scrollIntoView({ block: 'center' })
  }, [highlight, versionId])

  if (editing) {
    return (
      <TranscriptEditor
        meeting={meeting}
        transcript={editing}
        onSeek={onSeek}
        onCancel={() => setEditing(null)}
        onSaved={async () => {
          await onSaved()
          setEditing(null)
        }}
      />
    )
  }
  if (!transcript) {
    return (
      <p className="text-slate-500">
        {processing
          ? 'The transcript is being created. It appears here by itself; you can leave this page.'
          : 'There is no transcript yet. Upload a recording or a transcript in the Files tab.'}
      </p>
    )
  }
  if (showHistory) {
    return (
      <TranscriptHistory
        meetingId={meeting.id}
        current={transcript.versionNumber}
        canEdit={canEdit}
        onClose={() => setShowHistory(false)}
        onRestored={async () => {
          await onSaved()
          setShowHistory(false)
        }}
      />
    )
  }
  const button = 'flex items-center gap-2 rounded-xl border border-slate-200 px-3 py-2 text-sm font-medium hover:bg-slate-50'
  return (
    <>
      <div className="mb-5 flex flex-wrap items-center gap-3">
        <p className="mr-auto text-sm text-slate-500">
          {ORIGINS[transcript.origin]} · Version {transcript.versionNumber}
          {transcript.language && ` · ${formatLanguage(transcript.language)}`}
        </p>
        {transcript.versionNumber > 1 && (
          <button type="button" onClick={() => setShowHistory(true)} className={button}>
            <History className="size-4" aria-hidden="true" /> History
          </button>
        )}
        {canEdit && (
          <button type="button" onClick={() => setEditing(transcript)} className={button}>
            <Pencil className="size-4" aria-hidden="true" /> Correct transcript
          </button>
        )}
      </div>
      {canEdit && transcript.segments.some((s) => isNumbered(s.speaker)) && (
        <p className="mb-5 rounded-2xl bg-brand-50 p-4 text-sm">
          The voices were separated automatically. Click <strong>Correct transcript</strong> and give each speaker a name once, so that
          answers and notes can use the names.
        </p>
      )}
      {highlight && !transcript.segments.some((s) => s.id === highlight) && (
        <p className="mb-5 rounded-2xl bg-amber-50 p-4 text-amber-900">This line belongs to an older version of the transcript.</p>
      )}
      <ol className="space-y-5">
        {transcript.segments.map((segment) => (
          <li
            key={segment.id}
            ref={segment.id === highlight ? highlighted : null}
            className={segment.id === highlight ? '-mx-3 rounded-xl bg-brand-50 px-3 py-2' : ''}
          >
            <div className="flex items-baseline gap-2 text-sm">
              <span className="font-medium">{segment.speaker ?? 'Unknown speaker'}</span>
              <SegmentTime segment={segment} onSeek={onSeek} />
              {segment.confidence !== null && segment.confidence < LOW_CONFIDENCE && (
                <span className="rounded-full bg-amber-50 px-2 text-xs text-amber-800">Please check</span>
              )}
            </div>
            <p className="mt-1 leading-relaxed wrap-break-word">{segment.text}</p>
          </li>
        ))}
      </ol>
    </>
  )
}

export function SegmentTime({ segment, onSeek }) {
  if (segment.startMs === null) return null
  const time = formatTime(segment.startMs)
  if (!onSeek) return <span className="text-slate-500">{time}</span>
  return (
    <button type="button" onClick={() => onSeek(segment.startMs)} className="text-brand-600 hover:underline">
      {time}
    </button>
  )
}
