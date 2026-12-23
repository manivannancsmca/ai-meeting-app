import { RefreshCw, Sparkles, TriangleAlert } from 'lucide-react'
import { useState } from 'react'
import { getSummaryVersion, listSummaryVersions, requestNotes } from '../api/insights.js'
import { retryJob } from '../api/meetings.js'
import { useLoad } from '../hooks/useLoad.js'
import { formatDateTime } from '../utils/format.js'
import { isActiveJob } from '../utils/jobs.js'
import Button from './Button.jsx'
import ErrorMessage from './ErrorMessage.jsx'
import Select from './Select.jsx'
import SourceLink from './SourceLink.jsx'

const SECTIONS = [
  ['POINT', 'Important points'],
  ['QUESTION', 'Open questions'],
  ['RISK', 'Risks and blockers'],
  ['NEXT_STEP', 'Next steps'],
]

/**
 * @param state       answer of the server: job, outdated, summary
 * @param seekFor     returns a function that plays the moment of a source, or undefined
 * @param onChanged   called after new notes were requested
 */
export default function SummaryPanel({ meeting, state, actions = [], decisions = [], hasTranscript, canEdit, seekFor, onChanged }) {
  const [error, setError] = useState(null)
  const [old, setOld] = useState(null)
  const { job, outdated, summary: current } = state
  const active = isActiveJob(job)
  const history = useLoad(async () => (current?.versionNumber > 1 ? listSummaryVersions(meeting.id) : []), [meeting.id, current?.versionNumber])

  async function run(action) {
    setError(null)
    try {
      await action()
    } catch (e) {
      setError(e)
    }
  }
  const write = () =>
    run(async () => {
      await (job?.status === 'FAILED' ? retryJob(job.id) : requestNotes(meeting.id))
      setOld(null)
      await onChanged()
    })

  const progress = active && (
    <p role="status" className="rounded-2xl bg-brand-50 p-4 text-brand-700">
      {job.message ?? `The AI is writing the notes${job.progress ? `, ${job.progress}% done` : ''}. This can take several minutes; you can leave this page.`}
    </p>
  )
  const failed = job?.status === 'FAILED' && (
    <p role="alert" className="rounded-2xl bg-red-50 p-4 text-red-700">{job.message}</p>
  )

  if (!current) {
    return (
      <div className="space-y-4">
        <ErrorMessage error={error} />
        {progress}
        {failed}
        {!active && !hasTranscript && <p className="text-slate-500">There is no summary yet. Upload a recording or a transcript in the Files tab.</p>}
        {!active && hasTranscript && !failed && <p className="text-slate-500">There is no summary yet.</p>}
        {!active && hasTranscript && canEdit && (
          <Button onClick={write} className="inline-flex items-center gap-2">
            <Sparkles className="size-4" aria-hidden="true" /> {failed ? 'Try again' : 'Write summary'}
          </Button>
        )}
      </div>
    )
  }

  const summary = old ?? current
  const versions = (history.data ?? []).map((v) => [v.versionNumber, `Version ${v.versionNumber} · ${formatDateTime(v.createdAt)}`])
  const points = (kind) => summary.points.filter((p) => p.kind === kind)
  const confirmed = decisions.filter((d) => d.type === 'CONFIRMED')

  return (
    <div className="space-y-6">
      <ErrorMessage error={error} />
      {progress}
      {failed}
      {outdated && !active && (
        <p className="flex items-center gap-2 rounded-2xl bg-amber-50 p-4 text-amber-900">
          <TriangleAlert className="size-4 shrink-0" aria-hidden="true" />
          The transcript changed after these notes were written.{canEdit && ' In a long meeting, an update only reads the changed parts again.'}
        </p>
      )}
      <div className="flex flex-wrap items-center gap-3 text-sm text-slate-500">
        <span className="mr-auto">Written by AI ({summary.model}), may contain mistakes</span>
        {versions.length > 1 && (
          <Select
            aria-label="Summary version"
            entries={versions}
            value={summary.versionNumber}
            onChange={(e) => {
              const version = Number(e.target.value)
              run(async () => setOld(version === current.versionNumber ? null : await getSummaryVersion(meeting.id, version)))
            }}
          />
        )}
        {canEdit && !active && (
          <button type="button" onClick={write} className="flex items-center gap-2 rounded-xl border border-slate-200 px-3 py-2 font-medium text-slate-900 hover:bg-slate-50">
            <RefreshCw className="size-4" aria-hidden="true" /> {outdated ? 'Update notes' : 'Write again'}
          </button>
        )}
      </div>

      <section>
        {summary.objective && <p className="mb-2 font-medium">{summary.objective}</p>}
        <p className="leading-relaxed whitespace-pre-line">{summary.overview}</p>
        {meeting.participants.length > 0 && (
          <p className="mt-3 text-sm text-slate-500">Participants: {meeting.participants.map((p) => p.displayName).join(', ')}</p>
        )}
      </section>
      {points('TOPIC').length > 0 && (
        <Section title="Topics">
          <ul className="flex flex-wrap gap-2">
            {points('TOPIC').map((p, i) => <li key={i} className="rounded-full bg-slate-100 px-3 py-1 text-sm">{p.text}</li>)}
          </ul>
        </Section>
      )}
      {!old && confirmed.length > 0 && (
        <Section title="Decisions made">
          <Points items={confirmed.map((d) => ({ text: d.title, source: d.source }))} seekFor={seekFor} />
        </Section>
      )}
      {!old && actions.length > 0 && (
        <Section title="Action items">
          <Points items={actions.map((a) => ({ text: a.assignee ? `${a.title} (${a.assignee}${a.needsConfirmation ? '?' : ''})` : a.title, source: a.source }))} seekFor={seekFor} />
        </Section>
      )}
      {SECTIONS.filter(([kind]) => points(kind).length > 0).map(([kind, title]) => (
        <Section key={kind} title={title}>
          <Points items={points(kind)} seekFor={seekFor} />
        </Section>
      ))}
    </div>
  )
}

function Section({ title, children }) {
  return (
    <section>
      <h2 className="mb-2 text-lg font-medium">{title}</h2>
      {children}
    </section>
  )
}

function Points({ items, seekFor }) {
  return (
    <ul className="list-disc space-y-1.5 pl-5 marker:text-brand-600">
      {items.map((item, i) => (
        <li key={i}>
          {item.text} <SourceLink source={item.source} onSeek={seekFor(item.source)} />
        </li>
      ))}
    </ul>
  )
}
