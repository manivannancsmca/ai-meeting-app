import { createContext, useCallback, useContext, useMemo, useState } from 'react'
import { askQuestion } from '../api/assistant.js'
import { toHistory } from '../utils/conversation.js'

const AssistantContext = createContext(null)

/**
 * Keeps the conversations while the user moves between pages, so that opening a source does not lose the answer.
 * They only live in this browser tab and are gone after signing out or loading the page again.
 */
export function AssistantProvider({ children }) {
  const [conversations, setConversations] = useState({})

  const change = useCallback((key, update) => setConversations((all) => ({ ...all, [key]: update(all[key] ?? []) })), [])
  const value = useMemo(() => ({ conversations, change }), [conversations, change])
  return <AssistantContext value={value}>{children}</AssistantContext>
}

/** The conversation about one meeting, or about all meetings when meetingId is null. */
export function useConversation(meetingId) {
  const { conversations, change } = useContext(AssistantContext)
  const key = meetingId ?? 'all'
  const messages = conversations[key] ?? []
  // The server answers one question at a time for each user.
  const busy = Object.values(conversations).some((list) => list.some((m) => m.waiting))

  async function ask(question) {
    const id = crypto.randomUUID?.() ?? String(Math.random())
    const history = toHistory(messages)
    const finish = (result) => change(key, (list) => list.map((m) => (m.id === id ? { id, question, ...result } : m)))
    change(key, (list) => [...list, { id, question, waiting: true }])
    try {
      finish({ answer: await askQuestion(question, meetingId, history) })
    } catch (error) {
      finish({ error })
    }
  }

  return { messages, busy, ask, clear: () => change(key, () => []) }
}
