import { expect, test } from 'vitest'
import { numberSources, toHistory } from './conversation.js'

const source = (segmentId) => ({ meetingId: 'm', segmentId, text: 'x' })

test('a source gets one number, also when it proves several sentences', () => {
  const result = numberSources([
    { text: 'A', sources: [source('1'), source('2')] },
    { text: 'B', sources: [source('2'), source('3'), source('3')] },
  ])
  expect(result.sources).toHaveLength(3)
  expect(result.statements.map((s) => s.numbers)).toEqual([[1, 2], [2, 3]])
})

test('history has the last three answered questions', () => {
  const answered = (question) => ({ question, answer: { statements: [{ text: 'Yes.' }, { text: 'Sure.' }] } })
  const messages = [answered('1'), answered('2'), { question: 'failed', error: {} }, { question: 'none', answer: { statements: [] } }, answered('3'), answered('4')]
  expect(toHistory(messages).map((t) => t.question)).toEqual(['2', '3', '4'])
  expect(toHistory(messages)[0].answer).toBe('Yes. Sure.')
})
