import { ChevronRight, Video } from 'lucide-react'
import { Link } from 'react-router'
import { formatDate } from '../utils/format.js'
import StatusBadge from './StatusBadge.jsx'

export default function MeetingList({ meetings }) {
  return (
    <ul className="divide-y divide-slate-200 rounded-3xl border border-slate-200 bg-white">
      {meetings.map((meeting) => (
        <li key={meeting.id}>
          <Link to={`/meetings/${meeting.id}`} className="flex items-center gap-4 px-5 py-4 hover:bg-slate-50">
            <Video className="size-5 shrink-0 text-brand-600" aria-hidden="true" />
            <span className="min-w-0 flex-1">
              <span className="block truncate font-medium">{meeting.title}</span>
              <span className="block truncate text-sm text-slate-500">
                {formatDate(meeting.meetingDate)} · {meeting.ownerName}
              </span>
            </span>
            <StatusBadge job={meeting.job} />
            <ChevronRight className="size-4 shrink-0 text-slate-400" aria-hidden="true" />
          </Link>
        </li>
      ))}
    </ul>
  )
}
