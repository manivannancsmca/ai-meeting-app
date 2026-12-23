import { Plus, Search, Video } from 'lucide-react'
import { useDeferredValue, useState } from 'react'
import { useNavigate } from 'react-router'
import { listMeetings } from '../api/meetings.js'
import Button from '../components/Button.jsx'
import EmptyState from '../components/EmptyState.jsx'
import ErrorMessage from '../components/ErrorMessage.jsx'
import MeetingDialog from '../components/MeetingDialog.jsx'
import MeetingList from '../components/MeetingList.jsx'
import Select from '../components/Select.jsx'
import { useLoad } from '../hooks/useLoad.js'
import { usePolling } from '../hooks/usePolling.js'
import { isActiveJob } from '../utils/jobs.js'

export default function MeetingsPage() {
  const navigate = useNavigate()
  const [input, setInput] = useState('')
  const [page, setPage] = useState(0)
  const [archived, setArchived] = useState(false)
  const [creating, setCreating] = useState(false)
  const search = useDeferredValue(input)
  const { data, error, loading, reload } = useLoad(() => listMeetings({ search, archived, page }), [search, archived, page])
  usePolling(data?.items.some((m) => isActiveJob(m.job)) ?? false, reload)

  return (
    <>
      <div className="mb-6 flex flex-wrap items-center gap-3">
        <h1 className="mr-auto text-2xl font-semibold">Meetings & recordings</h1>
        <Select
          aria-label="Which meetings"
          options={{ active: 'Active', archived: 'Archived' }}
          value={archived ? 'archived' : 'active'}
          onChange={(e) => {
            setArchived(e.target.value === 'archived')
            setPage(0)
          }}
        />
        <label className="flex items-center gap-2 rounded-xl border border-slate-200 px-3.5 py-2.5 focus-within:border-brand-600">
          <Search className="size-4 text-slate-500" aria-hidden="true" />
          <input
            type="search"
            value={input}
            onChange={(e) => {
              setInput(e.target.value)
              setPage(0)
            }}
            placeholder="Search by title"
            aria-label="Search meetings by title"
            className="w-40 outline-none"
          />
        </label>
        <Button onClick={() => setCreating(true)} className="flex items-center gap-2">
          <Plus className="size-4" aria-hidden="true" /> New meeting
        </Button>
      </div>

      <ErrorMessage error={error} />
      {loading && <p className="text-slate-500">Loading…</p>}
      {data?.items.length === 0 && (
        <EmptyState icon={Video} title={search ? 'No matching meetings' : archived ? 'No archived meetings' : 'No meetings yet'}>
          {search ? 'Try another title.' : archived ? 'Open a meeting and archive it to move it here.' : 'Create a meeting, then upload its recording or transcript.'}
        </EmptyState>
      )}
      {data?.items.length > 0 && <MeetingList meetings={data.items} />}
      {data?.totalPages > 1 && (
        <nav aria-label="Pages" className="mt-4 flex items-center justify-center gap-4 text-sm">
          <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)} className="font-medium text-brand-600 disabled:text-slate-400">
            Previous
          </button>
          Page {page + 1} of {data.totalPages}
          <button type="button" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)} className="font-medium text-brand-600 disabled:text-slate-400">
            Next
          </button>
        </nav>
      )}
      {creating && <MeetingDialog onClose={() => setCreating(false)} onSaved={(m) => navigate(`/meetings/${m.id}`)} />}
    </>
  )
}
