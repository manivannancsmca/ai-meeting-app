import { jobLabel } from '../utils/jobs.js'

const STYLES = {
  QUEUED: 'bg-slate-100 text-slate-700',
  RUNNING: 'bg-brand-50 text-brand-700 tabular-nums',
  COMPLETED: 'bg-green-50 text-green-800',
  FAILED: 'bg-red-50 text-red-700',
}

export default function StatusBadge({ job }) {
  if (!job) return null
  return (
    <span title={job.status === 'RUNNING' ? 'Processing' : undefined} className={`rounded-full px-2.5 py-1 text-xs font-medium ${STYLES[job.status]}`}>
      {job.status === 'RUNNING' && <span className="sr-only">Processing </span>}
      {jobLabel(job)}
    </span>
  )
}
