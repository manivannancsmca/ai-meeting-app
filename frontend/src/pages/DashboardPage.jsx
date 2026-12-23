import { CalendarDays } from 'lucide-react'
import { Link } from 'react-router'
import { listMeetings } from '../api/meetings.js'
import { useAuth } from '../auth/AuthContext.jsx'
import EmptyState from '../components/EmptyState.jsx'
import ErrorMessage from '../components/ErrorMessage.jsx'
import MeetingList from '../components/MeetingList.jsx'
import { useLoad } from '../hooks/useLoad.js'
import { usePolling } from '../hooks/usePolling.js'
import { isActiveJob } from '../utils/jobs.js'

export default function DashboardPage() {
  const { user } = useAuth()
  const { data, error, loading, reload } = useLoad(() => listMeetings({ size: 5 }), [])
  usePolling(data?.items.some((m) => isActiveJob(m.job)) ?? false, reload)
  return (
    <>
      <h1 className="mb-6 text-2xl font-semibold">Welcome, {user.displayName}</h1>
      <div className="mb-3 flex items-center justify-between">
        <h2 className="text-lg font-medium">Recent meetings</h2>
        <Link to="/meetings" className="text-sm font-medium text-brand-600 hover:underline">All meetings</Link>
      </div>
      <ErrorMessage error={error} />
      {loading && <p className="text-slate-500">Loading…</p>}
      {data?.items.length === 0 && (
        <EmptyState icon={CalendarDays} title="Nothing to show yet">
          Create your first meeting under Meetings & recordings.
        </EmptyState>
      )}
      {data?.items.length > 0 && <MeetingList meetings={data.items} />}
    </>
  )
}
