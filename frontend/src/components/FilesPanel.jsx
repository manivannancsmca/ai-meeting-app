import { Download, FileAudio, FileText, RotateCcw, Trash2, Upload } from 'lucide-react'
import { useId, useState } from 'react'
import { ACCEPTED_FILES, createFileLink, deleteFile, MAX_FILE_BYTES, retryJob, transcribeFile, uploadFile } from '../api/meetings.js'
import { formatSize } from '../utils/format.js'
import { isActiveJob } from '../utils/jobs.js'
import { LANGUAGE_ENTRIES } from '../utils/languages.js'
import ConfirmDialog from './ConfirmDialog.jsx'
import ErrorMessage from './ErrorMessage.jsx'
import Select from './Select.jsx'
import StatusBadge from './StatusBadge.jsx'
import TranscribeForm from './TranscribeForm.jsx'

export default function FilesPanel({ meetingId, files, canEdit, onChanged, onDeleted }) {
  const inputId = useId()
  const [progress, setProgress] = useState(null)
  const [language, setLanguage] = useState('')
  const [error, setError] = useState(null)
  const [deleting, setDeleting] = useState(null)
  const uploading = progress !== null

  async function run(action) {
    setError(null)
    try {
      await action()
    } catch (e) {
      setError(e)
    }
  }

  async function handleUpload(file) {
    if (!file || uploading) return
    if (file.size > MAX_FILE_BYTES) {
      setError(new Error('Files can be up to 500 MB.'))
      return
    }
    setProgress(0)
    await run(async () => {
      await uploadFile(meetingId, file, language, setProgress)
      await onChanged()
    })
    setProgress(null)
  }

  const download = (file) =>
    run(async () => {
      const { url } = await createFileLink(file.id)
      const link = document.createElement('a')
      link.href = url
      link.download = file.name
      link.click()
    })

  return (
    <div className="space-y-4">
      <ErrorMessage error={error} />
      {canEdit && (
        <div>
          <Select label="Spoken language of the recording" entries={LANGUAGE_ENTRIES} value={language} disabled={uploading} onChange={(e) => setLanguage(e.target.value)} />
          <p className="mt-1.5 text-sm text-slate-500">
            Choose it before you upload. If people mix Hindi and English, choose Hindi.
          </p>
        </div>
      )}
      {canEdit && (
        <div
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => {
            e.preventDefault()
            handleUpload(e.dataTransfer.files[0])
          }}
          className="rounded-2xl border-2 border-dashed border-slate-200 p-6 text-center has-focus-visible:border-brand-600"
        >
          <Upload className="mx-auto size-6 text-brand-600" aria-hidden="true" />
          {uploading ? (
            <div className="mt-3">
              <progress value={progress} aria-label="Upload progress" className="w-full accent-brand-600" />
              <p className="text-sm text-slate-500">
                {progress < 1 ? `Uploading ${Math.round(progress * 100)}%` : 'Checking the file…'}
              </p>
            </div>
          ) : (
            <>
              <label htmlFor={inputId} className="mt-2 inline-block cursor-pointer font-medium text-brand-600 hover:underline">
                Choose a file or drop it here
              </label>
              <input
                id={inputId}
                type="file"
                accept={ACCEPTED_FILES}
                className="sr-only"
                onChange={(e) => {
                  handleUpload(e.target.files[0])
                  e.target.value = '' // allows choosing the same file again
                }}
              />
              <p className="mt-1 text-sm text-slate-500">
                Recordings: MP3, WAV, M4A, AAC, MP4, MOV, WebM up to 500 MB. Transcripts: TXT, PDF, DOCX, SRT, VTT up to 20 MB.
              </p>
            </>
          )}
        </div>
      )}
      {files.length === 0 && !canEdit && <p className="text-slate-500">No files yet.</p>}
      <ul className="space-y-3">
        {files.map((file) => {
          const Icon = file.kind === 'RECORDING' ? FileAudio : FileText
          return (
            <li key={file.id} className="rounded-2xl border border-slate-200 p-4">
              <div className="flex items-center gap-3">
                <Icon className="size-5 shrink-0 text-slate-500" aria-hidden="true" />
                <span className="min-w-0 flex-1">
                  <span className="block truncate">{file.name}</span>
                  <span className="text-sm text-slate-500">{formatSize(file.sizeBytes)}</span>
                </span>
                <StatusBadge job={file.job} />
                <button type="button" onClick={() => download(file)} aria-label={`Download ${file.name}`} className="rounded-xl p-2 hover:bg-slate-100">
                  <Download className="size-4" />
                </button>
                {file.canDelete && (
                  <button type="button" onClick={() => setDeleting(file)} aria-label={`Delete ${file.name}`} className="rounded-xl p-2 hover:bg-slate-100">
                    <Trash2 className="size-4" />
                  </button>
                )}
              </div>
              {file.job?.status === 'QUEUED' && file.job.message && (
                <p className="mt-2 text-sm text-slate-500">{file.job.message}</p>
              )}
              {file.kind === 'RECORDING' && !file.job && canEdit && (
                <p className="mt-2 text-sm text-slate-500">Not transcribed, because this meeting already had a transcript.</p>
              )}
              {file.kind === 'RECORDING' && !isActiveJob(file.job) && canEdit && (
                <details className="mt-2">
                  <summary className="cursor-pointer text-sm font-medium text-brand-600">
                    {file.job ? 'Transcribe again or in another language' : 'Transcribe this recording'}
                  </summary>
                  <TranscribeForm
                    file={file}
                    onStart={(chosen) => run(async () => { await transcribeFile(file.id, chosen); await onChanged() })}
                  />
                </details>
              )}
              {file.job?.status === 'FAILED' && (
                <div className="mt-2 flex flex-wrap items-center gap-3 text-sm text-red-700">
                  {file.job.message}
                  {canEdit && (
                    <button
                      type="button"
                      onClick={() => run(async () => { await retryJob(file.job.id); await onChanged() })}
                      className="inline-flex items-center gap-1 font-medium underline"
                    >
                      <RotateCcw className="size-3.5" aria-hidden="true" /> Try again
                    </button>
                  )}
                </div>
              )}
            </li>
          )
        })}
      </ul>
      {deleting && (
        <ConfirmDialog
          title="Delete this file?"
          confirm="Delete permanently"
          onClose={() => setDeleting(null)}
          onConfirm={async () => {
            await deleteFile(deleting.id)
            setDeleting(null)
            await onDeleted()
          }}
        >
          “{deleting.name}” will be deleted for everyone. This cannot be undone.{' '}
          {deleting.job?.status === 'COMPLETED'
            ? 'The transcript that was made from it and the notes stay.'
            : deleting.job && 'No transcript will be made from it.'}
        </ConfirmDialog>
      )}
    </div>
  )
}
