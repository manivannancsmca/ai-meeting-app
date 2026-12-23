import { useState } from 'react'
import { LANGUAGE_ENTRIES } from '../utils/languages.js'
import Button from './Button.jsx'
import Select from './Select.jsx'

/** Starts a transcription of an uploaded recording in a chosen language. */
export default function TranscribeForm({ file, onStart }) {
  const [language, setLanguage] = useState(file.language ?? '')
  const [busy, setBusy] = useState(false)

  async function handleSubmit(e) {
    e.preventDefault()
    setBusy(true)
    await onStart(language)
    setBusy(false)
  }

  return (
    <form onSubmit={handleSubmit} className="mt-2 space-y-3 text-sm">
      <div className="flex flex-wrap items-end gap-3">
        <Select label="Spoken language" entries={LANGUAGE_ENTRIES} value={language} onChange={(e) => setLanguage(e.target.value)} />
        <Button type="submit" disabled={busy}>Transcribe</Button>
      </div>
      <p className="text-slate-500">
        The result replaces the current transcript, and the AI writes the notes again. The current transcript stays in the history.
      </p>
    </form>
  )
}
