import { useState } from 'react'
import { createMeeting, updateMeeting } from '../api/meetings.js'
import { todayIso } from '../utils/format.js'
import Button from './Button.jsx'
import Dialog from './Dialog.jsx'
import ErrorMessage from './ErrorMessage.jsx'
import TextField from './TextField.jsx'

/** Creates a meeting, or edits the given one. */
export default function MeetingDialog({ meeting, onSaved, onClose }) {
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    const values = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    try {
      onSaved(meeting ? await updateMeeting(meeting.id, values) : await createMeeting(values))
    } catch (e) {
      setError(e)
      setBusy(false)
    }
  }

  return (
    <Dialog title={meeting ? 'Edit meeting' : 'New meeting'} onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <ErrorMessage error={error} />
        <TextField label="Title" name="title" required maxLength={200} defaultValue={meeting?.title} error={error?.fields.title} />
        <TextField label="Date" name="meetingDate" type="date" required defaultValue={meeting?.meetingDate ?? todayIso()} error={error?.fields.meetingDate} />
        <label className="block text-sm font-medium">
          Description (optional)
          <textarea
            name="description"
            rows={3}
            maxLength={2000}
            defaultValue={meeting?.description ?? ''}
            className="mt-1.5 w-full rounded-xl border border-slate-200 px-3.5 py-2.5 font-normal outline-brand-600"
          />
        </label>
        <Button type="submit" disabled={busy} className="w-full">
          {busy ? 'Saving…' : meeting ? 'Save' : 'Create meeting'}
        </Button>
      </form>
    </Dialog>
  )
}
