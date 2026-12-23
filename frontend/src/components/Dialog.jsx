import { X } from 'lucide-react'
import { useEffect, useId, useRef } from 'react'
import { createPortal } from 'react-dom'

/**
 * Uses the browser's own dialog, which handles focus and the Escape key. Render it only while open.
 * It is attached to the body, so that it is also visible when it belongs to a hidden tab.
 */
export default function Dialog({ title, onClose, children }) {
  const ref = useRef(null)
  const titleId = useId()
  useEffect(() => {
    const dialog = ref.current
    dialog.showModal()
    return () => dialog.close()
  }, [])

  return createPortal(
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
      className="m-auto w-[calc(100%-2rem)] max-w-lg rounded-3xl p-6 shadow-xl backdrop:bg-slate-900/40"
    >
      <div className="mb-5 flex items-center justify-between">
        <h2 id={titleId} className="text-xl font-semibold">{title}</h2>
        <button type="button" onClick={onClose} aria-label="Close" className="rounded-xl p-2 hover:bg-slate-100">
          <X className="size-5" />
        </button>
      </div>
      {children}
    </dialog>,
    document.body,
  )
}
