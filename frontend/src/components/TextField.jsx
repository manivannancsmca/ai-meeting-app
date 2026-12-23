import { useId } from 'react'

export default function TextField({ label, error, hint, ...props }) {
  const id = useId()
  const note = error || hint
  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-sm font-medium">
        {label}
      </label>
      <input
        id={id}
        aria-invalid={Boolean(error)}
        aria-describedby={note ? `${id}-note` : undefined}
        className={`w-full rounded-xl border bg-white px-3.5 py-2.5 outline-brand-600 ${error ? 'border-red-500' : 'border-slate-200'}`}
        {...props}
      />
      {note && (
        <p id={`${id}-note`} className={`mt-1 text-sm ${error ? 'text-red-600' : 'text-slate-500'}`}>
          {note}
        </p>
      )}
    </div>
  )
}
