import { Archive, ArchiveRestore, CalendarDays, Pencil, Share2, Trash2 } from 'lucide-react'
import { useRef, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { actionItems, decisions, getSummaryState } from '../api/insights.js'
import { deleteMeeting, getMeeting, getTranscript, listFiles, setArchived } from '../api/meetings.js'
import ActionItemsPanel from '../components/ActionItemsPanel.jsx'
import AskPanel from '../components/AskPanel.jsx'
import Avatar from '../components/Avatar.jsx'
import Button from '../components/Button.jsx'
import ConfirmDialog from '../components/ConfirmDialog.jsx'
import DecisionsPanel from '../components/DecisionsPanel.jsx'
import ErrorMessage from '../components/ErrorMessage.jsx'
import FilesPanel from '../components/FilesPanel.jsx'
import MeetingDialog from '../components/MeetingDialog.jsx'
import RecordingPlayer from '../components/RecordingPlayer.jsx'
import ShareDialog from '../components/ShareDialog.jsx'
import SummaryPanel from '../components/SummaryPanel.jsx'
import TranscriptPanel from '../components/TranscriptPanel.jsx'
import { useLoad } from '../hooks/useLoad.js'
import { usePolling } from '../hooks/usePolling.js'
import { formatDate } from '../utils/format.js'
import { isActiveJob } from '../utils/jobs.js'

const TABS = ['Summary', 'Action items', 'Decisions', 'Transcript', 'Files']

export default function MeetingPage() {
  const { id } = useParams()
  return <Meeting key={id} id={id} />
}

function Meeting({ id }) {
  const navigate = useNavigate()
  const playerRef = useRef(null)
  const [params, setParams] = useSearchParams()
  const line = params.get('line') // the transcript line of a source
  const [tab, setTab] = useState(line ? 'Transcript' : TABS[0])
  const [shownLine, setShownLine] = useState(line)
  if (line !== shownLine) {
    setShownLine(line)
    if (line) setTab('Transcript')
  }
  const [dialog, setDialog] = useState(null)
  const [error, setError] = useState(null)
  const meeting = useLoad(() => getMeeting(id), [id])
  const files = useLoad(() => listFiles(id), [id])

  // The transcript is loaded again whenever another job completes.
  const completedJobs = files.data?.filter((f) => f.job?.status === 'COMPLETED').length ?? 0
  const transcript = useLoad(() => getTranscript(id), [id, completedJobs])

  const processing = files.data?.some((f) => isActiveJob(f.job))
  usePolling(processing, files.reload)

  // A finished transcript starts the notes, and finished notes bring new action items and decisions.
  const notes = useLoad(() => getSummaryState(id), [id, completedJobs])
  const notesVersion = notes.data?.summary?.versionNumber
  const actions = useLoad(() => actionItems.list(id), [id, notesVersion])
  const decided = useLoad(() => decisions.list(id), [id, notesVersion])
  usePolling(isActiveJob(notes.data?.job), notes.reload)

  if (meeting.loading) return <p className="text-slate-500">Loading…</p>
  if (!meeting.data) {
    return (
      <div className="space-y-4">
        <ErrorMessage error={meeting.error} />
        <Link to="/meetings" className="font-medium text-brand-600 hover:underline">Back to meetings</Link>
      </div>
    )
  }

  const m = meeting.data
  const isOwner = m.access === 'OWNER'
  const canEdit = isOwner || m.access === 'EDITOR'
  // The times in a transcript only fit the recording it was made from. Otherwise the newest recording is shown.
  const recordings = files.data?.filter((f) => f.kind === 'RECORDING') ?? []
  const recording = recordings.find((f) => f.id === transcript.data?.sourceFileId) ?? recordings[0]
  const iconButton = 'rounded-xl border border-slate-200 p-3 hover:bg-slate-50'

  function seek(ms) {
    const player = playerRef.current
    if (!player) return
    player.currentTime = ms / 1000
    player.play().catch(() => {}) // the player shows its own error
    player.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }

  /** The time of a source only fits the recording that is shown if both belong to the same file. */
  const seekFor = (source) => (recording && source?.fileId && source.fileId === transcript.data?.sourceFileId ? seek : undefined)

  async function archive(archived) {
    setError(null)
    try {
      await setArchived(id, archived)
      await meeting.reload()
    } catch (e) {
      setError(e)
    }
  }

  return (
    <div className="mx-auto flex max-w-4xl flex-col gap-8 xl:max-w-none xl:flex-row xl:items-start">
      <div className="min-w-0 flex-1 rounded-3xl border border-slate-200 p-4 md:p-8">
        {recording && <RecordingPlayer key={recording.id} file={recording} playerRef={playerRef} />}

        {m.archived && (
          <p className={`flex flex-wrap items-center gap-3 rounded-2xl bg-slate-100 p-4 text-slate-700 ${recording ? 'mt-6' : 'mb-6'}`}>
            <span className="min-w-0 flex-1 basis-64">
              This meeting is archived. It is left out of the meeting list and of questions about all meetings.
            </span>
            {isOwner && (
              <button type="button" onClick={() => archive(false)} className="flex items-center gap-2 font-medium text-brand-600 hover:underline">
                <ArchiveRestore className="size-4" aria-hidden="true" /> Move back
              </button>
            )}
          </p>
        )}
        <ErrorMessage error={error} />
        <header className={`flex flex-wrap items-start gap-3 ${recording ? 'mt-6' : ''}`}>
          <div className="min-w-0 flex-1 basis-64">
            <h1 className="text-2xl font-semibold wrap-break-word">{m.title}</h1>
            <div className="mt-2 flex flex-wrap items-center gap-3 text-slate-500">
              <CalendarDays className="size-4" aria-hidden="true" />
              {formatDate(m.meetingDate)}
              <span className="flex -space-x-2">
                {m.participants.slice(0, 5).map((p) => (
                  <Avatar key={p.id} name={p.displayName} className="ring-2 ring-white" />
                ))}
              </span>
              {m.participants.length > 5 && <span className="text-sm">+{m.participants.length - 5}</span>}
            </div>
          </div>
          {canEdit && (
            <button type="button" onClick={() => setDialog('edit')} aria-label="Edit meeting" className={iconButton}>
              <Pencil className="size-4" />
            </button>
          )}
          {isOwner && (
            <>
              {!m.archived && (
                <button type="button" onClick={() => archive(true)} aria-label="Archive meeting" title="Archive for everyone" className={iconButton}>
                  <Archive className="size-4" />
                </button>
              )}
              <button type="button" onClick={() => setDialog('delete')} aria-label="Delete meeting" className={iconButton}>
                <Trash2 className="size-4" />
              </button>
              <Button onClick={() => setDialog('share')} className="flex items-center gap-2">
                <Share2 className="size-4" aria-hidden="true" /> Share
              </Button>
            </>
          )}
        </header>
        {m.description && <p className="mt-4 whitespace-pre-line text-slate-600">{m.description}</p>}

        <div role="tablist" className="mt-6 flex overflow-x-auto overflow-y-hidden border-b border-slate-200">
          {TABS.map((name) => (
            <button
              key={name}
              type="button"
              role="tab"
              aria-selected={tab === name}
              onClick={() => {
                setTab(name)
                if (line) setParams({}, { replace: true }) // the same source can then be opened again
              }}
              className={`flex-1 border-b-2 px-3 py-3 whitespace-nowrap ${tab === name ? 'border-brand-600 font-medium text-brand-700' : 'border-transparent text-slate-500'}`}
            >
              {name}
            </button>
          ))}
        </div>
        <div role="tabpanel" aria-label={tab} className="pt-6">
          {tab === 'Summary' && (
            <>
              <ErrorMessage error={notes.error} />
              {notes.loading && <p className="text-slate-500">Loading…</p>}
              {notes.data && (
                <SummaryPanel
                  meeting={m}
                  state={notes.data}
                  actions={actions.data}
                  decisions={decided.data}
                  hasTranscript={Boolean(transcript.data)}
                  canEdit={canEdit}
                  seekFor={seekFor}
                  onChanged={notes.reload}
                />
              )}
            </>
          )}
          {tab === 'Action items' && (
            <>
              <ErrorMessage error={actions.error} />
              {actions.data && <ActionItemsPanel meeting={m} items={actions.data} canEdit={canEdit} seekFor={seekFor} onChanged={actions.reload} />}
            </>
          )}
          {tab === 'Decisions' && (
            <>
              <ErrorMessage error={decided.error} />
              {decided.data && <DecisionsPanel meeting={m} decisions={decided.data} canEdit={canEdit} seekFor={seekFor} onChanged={decided.reload} />}
            </>
          )}
          {/* Stays on the page while hidden, so that switching tabs does not lose unsaved corrections. */}
          <div hidden={tab !== 'Transcript'}>
            <ErrorMessage error={transcript.error} />
            {transcript.loading && <p className="text-slate-500">Loading…</p>}
            {transcript.data !== undefined && (
              <TranscriptPanel
                meeting={m}
                transcript={transcript.data}
                processing={processing}
                highlight={tab === 'Transcript' ? line : null}
                canEdit={canEdit}
                onSeek={recording && transcript.data?.sourceFileId ? seek : undefined}
                onSaved={() => Promise.all([transcript.reload(), notes.reload()])}
              />
            )}
          </div>
          {tab === 'Files' && (
            <>
              <ErrorMessage error={files.error} />
              {files.data && <FilesPanel meetingId={id} files={files.data} canEdit={canEdit} onChanged={files.reload} onDeleted={() => Promise.all([files.reload(), transcript.reload(), notes.reload(), actions.reload(), decided.reload()])} />}
            </>
          )}
        </div>
      </div>
      <AskPanel meetingId={id} className="h-[36rem] xl:sticky xl:top-10 xl:h-[calc(100dvh-5rem)] xl:w-md xl:shrink-0" />

      {dialog === 'edit' && (
        <MeetingDialog
          meeting={m}
          onClose={() => setDialog(null)}
          onSaved={() => {
            setDialog(null)
            meeting.reload()
          }}
        />
      )}
      {dialog === 'share' && <ShareDialog meeting={m} onChanged={meeting.reload} onClose={() => setDialog(null)} />}
      {dialog === 'delete' && (
        <ConfirmDialog
          title="Delete this meeting?"
          confirm="Delete permanently"
          onClose={() => setDialog(null)}
          onConfirm={async () => {
            await deleteMeeting(id)
            navigate('/meetings', { replace: true })
          }}
        >
          “{m.title}” with all its files and transcripts will be deleted for everyone. This cannot be undone.
        </ConfirmDialog>
      )}
    </div>
  )
}
