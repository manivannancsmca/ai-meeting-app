import { useState } from 'react'
import Button from './Button.jsx'
import Dialog from './Dialog.jsx'
import ErrorMessage from './ErrorMessage.jsx'

/** Form dialog. Calls onSave with the values of all fields. */
export default function ItemDialog({ title, onSave, onClose, children, footer }) {
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    const values = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    try {
      await onSave(values)
    } catch (e) {
      setError(e)
      setBusy(false)
    }
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <ErrorMessage error={error} />
        {children}
        <Button type="submit" disabled={busy} className="w-full">{busy ? 'Saving…' : 'Save'}</Button>
      </form>
      {footer}
    </Dialog>
  )
}
