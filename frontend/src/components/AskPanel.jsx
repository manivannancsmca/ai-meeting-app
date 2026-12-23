import { Send, Sparkles } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { getBudget } from '../api/assistant.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { useConversation } from '../hooks/AssistantContext.jsx'
import { useLoad } from '../hooks/useLoad.js'
import { numberSources } from '../utils/conversation.js'
import { formatBudget, formatDate, formatTime } from '../utils/format.js'
import Avatar from './Avatar.jsx'
import ErrorMessage from './ErrorMessage.jsx'

const SLOW_AFTER_MS = 20_000
const EXAMPLES = {
  one: ['Summarize this meeting.', 'What are the open tasks?', 'What was decided?'],
  all: ['What are my open tasks?', 'What was decided in the last meeting?', 'What issues were discussed in the last five meetings?'],
}

/** Chat about one meeting, or about all meetings when meetingId is missing. */
export default function AskPanel({ meetingId = null, className = '' }) {
  const { user } = useAuth()
  const { messages, busy, ask, clear } = useConversation(meetingId)
  // Loaded again after each answer. If it fails, the line is just not shown.
  const { data: budget } = useLoad(getBudget, [busy])
  const [text, setText] = useState('')
  const listRef = useRef(null)

  // Only the list scrolls, not the page. The start of a long answer stays visible.
  useEffect(() => {
    const list = listRef.current
    list.scrollTop = list.lastElementChild ? list.lastElementChild.offsetTop - list.offsetTop : 0
  }, [messages])

  function submit(question) {
    if (busy || !question.trim()) return
    setText('')
    ask(question.trim())
  }

  return (
    <section aria-label="Ask AI" className={`flex flex-col ${className}`}>
      <div className="mb-4 flex items-center justify-between">
        <h2 className="text-xl font-semibold">Ask AI</h2>
        {messages.length > 0 && !busy && (
          <button type="button" onClick={clear} className="text-sm font-medium text-brand-600 hover:underline">New conversation</button>
        )}
      </div>
      <div className="flex min-h-0 flex-1 flex-col rounded-3xl border border-slate-200 p-4 md:p-6">
        <ol ref={listRef} aria-live="polite" className="min-h-0 flex-1 space-y-5 overflow-y-auto">
          {messages.map((message) => (
            <li key={message.id} className="space-y-4">
              <div className="flex items-start gap-3">
                <p className="flex-1 rounded-2xl bg-slate-100 p-4 wrap-anywhere">{message.question}</p>
                <Avatar name={user.displayName} />
              </div>
              <div className="flex items-start gap-3">
                <span className="grid size-8 shrink-0 place-items-center rounded-full bg-brand-600 text-white">
                  <Sparkles className="size-4" aria-hidden="true" />
                </span>
                <div className="min-w-0 flex-1 rounded-2xl border border-slate-200 p-4">
                  {message.waiting && <Waiting />}
                  <ErrorMessage error={message.error} />
                  {message.answer && <Answer answer={message.answer} oneMeeting={meetingId !== null} />}
                </div>
              </div>
            </li>
          ))}
        </ol>
        {messages.length === 0 && (
          <ul className="mb-4 space-y-2">
            {EXAMPLES[meetingId ? 'one' : 'all'].map((example) => (
              <li key={example}>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => submit(example)}
                  className="rounded-2xl border border-slate-200 bg-slate-50 px-4 py-2 text-left hover:bg-slate-100 disabled:opacity-50"
                >
                  {example}
                </button>
              </li>
            ))}
          </ul>
        )}
        <form
          onSubmit={(e) => {
            e.preventDefault()
            submit(text)
          }}
          className="mt-4 flex items-center gap-2 rounded-2xl border border-slate-200 p-2 focus-within:border-brand-600"
        >
          <input
            value={text}
            onChange={(e) => setText(e.target.value)}
            maxLength={500}
            aria-label="Your question"
            placeholder={meetingId ? 'Ask about this meeting…' : 'Ask about your meetings…'}
            className="min-w-0 flex-1 px-2 py-1.5 outline-none"
          />
          <button
            type="submit"
            aria-label="Send"
            disabled={busy || !text.trim()}
            className="rounded-xl bg-brand-600 p-2.5 text-white hover:bg-brand-700 disabled:opacity-50"
          >
            <Send className="size-4" />
          </button>
        </form>
        <p className="mt-2 text-xs text-slate-500">AI can make mistakes. Check the sources.</p>
        {budget && <p className="mt-1 text-xs text-slate-500">{formatBudget(budget)}</p>}
      </div>
    </section>
  )
}

function Waiting() {
  const [slow, setSlow] = useState(false)
  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), SLOW_AFTER_MS)
    return () => clearTimeout(timer)
  }, [])
  return (
    <p role="status" className="animate-pulse text-slate-500">
      {slow ? 'Still working. This can take a few minutes, especially while the AI is writing meeting notes.' : 'Searching and reading…'}
    </p>
  )
}

function Answer({ answer, oneMeeting }) {
  const { statements, sources } = numberSources(answer.statements)
  return (
    <>
      {answer.message && <p>{answer.message}</p>}
      <div className="space-y-2">
        {statements.map((statement, i) => (
          <p key={i} className="leading-relaxed wrap-anywhere">
            {statement.text} <span className="text-sm whitespace-nowrap text-brand-600">[{statement.numbers.join(', ')}]</span>
          </p>
        ))}
      </div>
      {sources.length > 0 && (
        <ol aria-label="Sources" className="mt-4 space-y-2 border-t border-slate-200 pt-3 text-sm">
          {sources.map((source, i) => (
            <li key={i} className="flex gap-2">
              <span className="text-brand-600">[{i + 1}]</span>
              <SourceEntry source={source} oneMeeting={oneMeeting} />
            </li>
          ))}
        </ol>
      )}
      <p className="mt-3 text-xs text-slate-500">
        Searched: {answer.searched}.
        {!oneMeeting && answer.notSearchable > 0 && ` Not ready for questions yet: ${answer.notSearchable}.`}
      </p>
    </>
  )
}

/** Opens the meeting at the transcript line. Tasks and decisions added by a person have no line. */
function SourceEntry({ source, oneMeeting }) {
  const time = source.startMs === null ? null : formatTime(source.startMs)
  const place = [!oneMeeting && `${source.meetingTitle}, ${formatDate(source.meetingDate)}`, time].filter(Boolean).join(' · ')
  return (
    <div className="min-w-0 wrap-anywhere text-slate-600">
      <Link
        to={`/meetings/${source.meetingId}${source.segmentId ? `?line=${source.segmentId}` : ''}`}
        className="font-medium text-brand-600 hover:underline"
      >
        {place || 'Open'}
      </Link>
      <p className="line-clamp-3">{source.speaker && `${source.speaker}: `}{source.text}</p>
    </div>
  )
}
