import { expect, test } from 'vitest'
import { change, isNumbered, setSpeaker, toEdits } from './transcriptEdit.js'

const lines = (...speakers) => speakers.map((speaker, i) => ({ id: `s${i}`, speaker, text: `Text ${i}` }))
const speakers = (draft) => draft.map((s) => s.speaker)

test('names speakers from top to bottom', () => {
  let draft = lines(null, null, null, null)
  draft = setSpeaker(draft, 0, 'Ana', 'onwards')
  draft = setSpeaker(draft, 1, ' Ravi ', 'onwards')
  draft = setSpeaker(draft, 3, 'Ana', 'onwards')
  expect(speakers(draft)).toEqual(['Ana', 'Ravi', 'Ravi', 'Ana'])
})

test('changes one line, a run of lines or all lines of a speaker', () => {
  const draft = lines('A', 'A', 'B', 'A')
  expect(speakers(setSpeaker(draft, 0, 'X', 'line'))).toEqual(['X', 'A', 'B', 'A'])
  expect(speakers(setSpeaker(draft, 0, 'X', 'onwards'))).toEqual(['X', 'X', 'B', 'A'])
  expect(speakers(setSpeaker(draft, 0, 'X', 'all'))).toEqual(['X', 'X', 'B', 'X'])
  expect(speakers(setSpeaker(draft, 2, ' ', 'line'))).toEqual(['A', 'A', null, 'A'])
})

test('recognizes voices without a name', () => {
  expect(['Speaker 2', 'Speaker 12', 'Ana', 'Speaker Ana', null].map(isNumbered)).toEqual([true, true, false, false, false])
})

test('sends only what changed', () => {
  const original = lines('A', 'A', 'A', null)
  let draft = change(original, 0, { text: 'Better' })
  draft = change(draft, 1, { removed: true })
  draft = change(draft, 2, { text: 'Text 2 ' })
  draft = setSpeaker(draft, 3, 'B', 'line')
  expect(toEdits(original, draft)).toEqual([
    { segmentId: 's0', speaker: 'A', text: 'Better', removed: false },
    { segmentId: 's1', removed: true },
    { segmentId: 's3', speaker: 'B', text: null, removed: false },
  ])
})
