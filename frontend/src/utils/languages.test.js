import { expect, test } from 'vitest'
import { LANGUAGE_ENTRIES } from './languages.js'

test('offers detection first, then languages by name', () => {
  expect(LANGUAGE_ENTRIES.slice(0, 3)).toEqual([['', 'Detect automatically'], ['ar', 'Arabic'], ['bn', 'Bangla']])
  expect(LANGUAGE_ENTRIES).toContainEqual(['hi', 'Hindi'])
})
