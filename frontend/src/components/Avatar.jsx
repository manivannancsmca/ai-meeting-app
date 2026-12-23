import { initials } from '../utils/format.js'

export default function Avatar({ name, className = '' }) {
  return (
    <span
      title={name}
      className={`grid size-9 shrink-0 place-items-center rounded-full bg-blue-200 text-xs font-medium text-brand-700 ${className}`}
    >
      {initials(name)}
    </span>
  )
}
