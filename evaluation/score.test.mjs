import assert from 'node:assert/strict'
import { test } from 'node:test'
import { factScore, itemScore, questionScore } from './score.mjs'

test('finds items, checks details, reports missing and extra ones', () => {
  const expected = [{ name: 'A', words: ['video'], assignee: 'Paula', due: null }, { name: 'B', words: ['list'], assignee: 'Viktor', due: '2026-12-18' }, { name: 'C', words: ['certificate'], assignee: null, due: null }]
  const items = [{ title: 'Send list', description: 'Before the video', assignee: 'Ken', dueDate: '2026-12-18' }, { title: 'Record Video', assignee: 'Paula', dueDate: null }, { title: 'Dance' }, { title: 'Sing' }]
  const score = itemScore(expected, ['sing'], items, ['assignee', 'due'])
  assert.deepEqual([score.found, score.of, score.correct, score.checked], [2, 3, 3, 4])
  assert.deepEqual([score.missing, score.extra], [['C'], ['Dance']])
})

test('one result does not count twice', () => {
  const expected = [{ name: 'A', words: ['price'], type: 'CONFIRMED' }, { name: 'B', words: ['price'], type: 'OPEN' }]
  assert.equal(itemScore(expected, [], [{ title: 'Price stays', type: 'CONFIRMED' }], ['type']).found, 1)
})

test('facts must be in one line', () => {
  assert.deepEqual(factScore({ facts: { x: ['a1', 'b1'], y: ['c1'] }, forbidden: ['zz'] }, 'a1\nb1 c1 zz'), { of: 2, found: 1, missing: ['x'], wrong: ['zz'] })
})

test('a question without an answer in the meeting must not be answered', () => {
  assert.equal(questionScore({ none: true }, '').ok, true)
  assert.equal(questionScore({ none: true }, 'Yes').ok, false)
  assert.equal(questionScore({ words: ['yes'] }, '').ok, false)
  assert.equal(questionScore({ words: ['yes'] }, 'Yes.').ok, true)
})
