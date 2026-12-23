import { useState } from 'react'
import Button from './Button.jsx'
import Dialog from './Dialog.jsx'
import ErrorMessage from './ErrorMessage.jsx'

/** Asks before something is deleted for good. It stays open and shows the reason if that fails. */
export default function ConfirmDialog({ title, confirm, onConfirm, onClose, children }) {
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function handleConfirm() {
    setBusy(true)
    try {
      await onConfirm()
    } catch (e) {
      setError(e)
      setBusy(false)
    }
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <p className="mb-5 text-slate-600">{children}</p>
      <ErrorMessage error={error} />
      <Button onClick={handleConfirm} disabled={busy} className="mt-3 bg-red-600 hover:bg-red-700">{confirm}</Button>
    </Dialog>
  )
}
