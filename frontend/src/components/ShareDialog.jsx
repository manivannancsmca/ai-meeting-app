import { Trash2 } from 'lucide-react'
import { useState } from 'react'
import { addParticipant, changeAccess, removeParticipant } from '../api/meetings.js'
import Avatar from './Avatar.jsx'
import Button from './Button.jsx'
import Dialog from './Dialog.jsx'
import ErrorMessage from './ErrorMessage.jsx'
import TextField from './TextField.jsx'

const LEVELS = [
  ['NONE', 'No access'],
  ['VIEWER', 'Can view'],
  ['EDITOR', 'Can edit'],
]

function AccessSelect(props) {
  return (
    <select className="rounded-xl border border-slate-200 bg-white px-3 py-2.5 text-sm outline-brand-600" {...props}>
      {LEVELS.map(([value, label]) => (
        <option key={value} value={value}>{label}</option>
      ))}
    </select>
  )
}

/** Participants and their access. Shown to the owner only. */
export default function ShareDialog({ meeting, onChanged, onClose }) {
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function run(action) {
    setBusy(true)
    setError(null)
    try {
      await action()
      await onChanged()
      return true
    } catch (e) {
      setError(e)
      return false
    } finally {
      setBusy(false)
    }
  }

  async function handleAdd(event) {
    event.preventDefault()
    const form = event.currentTarget
    const { person, access } = Object.fromEntries(new FormData(form))
    const who = person.includes('@') ? { email: person.trim() } : { displayName: person }
    if (await run(() => addParticipant(meeting.id, { ...who, access }))) form.reset()
  }

  return (
    <Dialog title="Participants and sharing" onClose={onClose}>
      <div className="space-y-5">
        <ErrorMessage error={error} />
        <form onSubmit={handleAdd} className="space-y-3">
          <TextField label="Add a person" name="person" required maxLength={254} hint="Email of an account, or just a name for someone without one" />
          <div className="flex gap-3">
            <AccessSelect name="access" aria-label="Access for the new person" defaultValue="VIEWER" />
            <Button type="submit" disabled={busy}>Add</Button>
          </div>
        </form>
        <ul className="space-y-3">
          {meeting.participants.map((p) => (
            <li key={p.id} className="flex items-center gap-3">
              <Avatar name={p.displayName} />
              <span className="min-w-0 flex-1">
                <span className="block truncate">{p.displayName}</span>
                <span className="block truncate text-sm text-slate-500">{p.email ?? 'No account'}</span>
              </span>
              {p.email && (
                <AccessSelect
                  aria-label={`Access for ${p.displayName}`}
                  value={p.access}
                  disabled={busy}
                  onChange={(e) => run(() => changeAccess(meeting.id, p.id, e.target.value))}
                />
              )}
              <button
                type="button"
                disabled={busy}
                onClick={() => run(() => removeParticipant(meeting.id, p.id))}
                aria-label={`Remove ${p.displayName}`}
                className="rounded-xl p-2 text-slate-500 hover:bg-slate-100"
              >
                <Trash2 className="size-4" />
              </button>
            </li>
          ))}
        </ul>
      </div>
    </Dialog>
  )
}
