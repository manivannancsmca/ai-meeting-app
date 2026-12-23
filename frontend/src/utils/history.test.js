import { expect, test } from 'vitest'
import { describeVersion, withContext } from './history.js'

test('describes how a version was made', () => {
  expect(describeVersion({ origin: 'IMPORT', fileName: 'a.txt' })).toBe('Uploaded: a.txt')
  expect(describeVersion({ origin: 'SPEECH', fileName: null })).toBe('Transcribed from a deleted file')
  expect(describeVersion({ origin: 'RESTORE', restoredVersion: 2, createdBy: 'Ana' })).toBe('Version 2 restored by Ana')
})

test('folds unchanged passages but keeps the neighbours of a change', () => {
  const line = (text, change = null) => ({ text, change })
  const lines = [line('a'), line('b'), line('c'), line('d', 'ADDED'), line('e'), line('f')]
  expect(withContext(lines)).toEqual([{ skipped: 2 }, line('c'), line('d', 'ADDED'), line('e'), { skipped: 1 }])
  expect(withContext([])).toEqual([])
})
