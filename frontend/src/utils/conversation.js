const TURNS = 3

/** The last answered questions, in the form the server needs to understand "And by when?". */
export function toHistory(messages) {
  return messages
    .filter((m) => m.answer?.statements.length > 0)
    .slice(-TURNS)
    .map((m) => ({ question: m.question, answer: m.answer.statements.map((s) => s.text).join(' ').slice(0, 5000) }))
}

/** Numbers the sources of an answer from 1. A line that proves several sentences keeps its number. */
export function numberSources(statements) {
  const sources = []
  const numbered = statements.map((statement) => ({
    text: statement.text,
    numbers: statement.sources.map((source) => {
      const same = sources.findIndex((s) => s.meetingId === source.meetingId && s.segmentId === source.segmentId && s.text === source.text)
      return same >= 0 ? same + 1 : sources.push(source)
    }),
  }))
  return { sources, statements: numbered.map((s) => ({ ...s, numbers: [...new Set(s.numbers)] })) }
}
