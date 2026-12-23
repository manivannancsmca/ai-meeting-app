// The rules of the transcript editor, kept apart from the screen so that they are easy to test.
// A draft is the list of segments with the user's changes. Removed lines stay in it, marked as removed.

export const SCOPES = [
  ['onwards', 'From here until the speaker changes'],
  ['line', 'Only this line'],
  ['all', 'All lines of this speaker'],
]

/** True for names such as "Speaker 2", which the speech service gives to a voice. */
export const isNumbered = (speaker) => /^Speaker \d+$/.test(speaker ?? '')

/** Gives lines a new speaker. An empty name means unknown. */
export function setSpeaker(draft, index, name, scope) {
  const speaker = name.trim() || null
  const old = draft[index].speaker
  let end = draft.length
  if (scope === 'onwards') {
    const next = draft.findIndex((s, i) => i > index && !s.removed && s.speaker !== old)
    if (next >= 0) end = next
  }
  return draft.map((segment, i) => {
    const matches = scope === 'all' ? segment.speaker === old : scope === 'line' ? i === index : i >= index && i < end
    return matches ? { ...segment, speaker } : segment
  })
}

export const change = (draft, index, values) => draft.map((s, i) => (i === index ? { ...s, ...values } : s))

/** Only the lines that differ from the original, in the form the API expects. */
export function toEdits(original, draft) {
  return draft.flatMap((segment, i) => {
    const before = original[i]
    if (segment.removed) return [{ segmentId: segment.id, removed: true }]
    const text = segment.text.trim() === before.text ? null : segment.text.trim()
    if (text === null && segment.speaker === before.speaker) return []
    return [{ segmentId: segment.id, speaker: segment.speaker, text, removed: false }]
  })
}
