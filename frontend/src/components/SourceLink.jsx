import { Quote } from 'lucide-react'
import { useId, useState } from 'react'
import { formatTime } from '../utils/format.js'

/** Shows the transcript line that proves a statement. @param onSeek plays the moment, or undefined if impossible */
export default function SourceLink({ source, onSeek }) {
  const [open, setOpen] = useState(false)
  const id = useId()
  if (!source) return null
  const time = source.startMs === null ? null : formatTime(source.startMs)
  return (
    <>
      <button
        type="button"
        aria-expanded={open}
        aria-controls={id}
        onClick={() => setOpen(!open)}
        className="inline-flex items-center gap-1 rounded-lg px-1.5 text-sm whitespace-nowrap text-brand-600 hover:bg-brand-50"
      >
        <Quote className="size-3" aria-hidden="true" /> {time ?? 'Source'}
      </button>
      <span id={id} hidden={!open} className="my-1.5 block w-full border-l-2 border-brand-600 pl-3 text-sm text-slate-600">
        <span className="font-medium">{source.speaker ?? 'Unknown speaker'}:</span> {source.text}{' '}
        {time && onSeek && (
          <button type="button" onClick={() => onSeek(source.startMs)} className="font-medium text-brand-600 hover:underline">
            Play from {time}
          </button>
        )}
      </span>
    </>
  )
}
