import { useState } from 'react'

/** Shared by action items and decisions: which item is in the dialog, saving, deleting and errors. */
export function useEditableList({ meetingId, resource, onChanged }) {
  const [editing, setEditing] = useState(null) // an item, or {} for a new one
  const [error, setError] = useState(null)

  /** Shows the error in the list and still loads the current state, because the item may have been replaced. */
  async function run(action) {
    setError(null)
    try {
      await action()
    } catch (e) {
      setError(e)
    }
    await onChanged()
  }

  return {
    editing,
    setEditing,
    error,
    update: (item, values) => run(() => resource.update(meetingId, item.id, { ...item, ...values })),
    remove: (item) => run(() => resource.remove(meetingId, item.id)),
    /** Used by the dialog, which shows errors itself. */
    async save(values) {
      await (editing.id ? resource.update(meetingId, editing.id, values) : resource.create(meetingId, values))
      setEditing(null)
      await onChanged()
    },
  }
}
