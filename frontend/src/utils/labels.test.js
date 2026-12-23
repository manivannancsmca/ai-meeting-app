import { expect, test } from 'vitest'
import { describeChange } from './labels.js'

test('describes changes in words', () => {
  expect(describeChange({ field: 'status', oldValue: 'PENDING', newValue: 'IN_PROGRESS' })).toBe('Status: Pending → In progress')
  expect(describeChange({ field: 'assignee', oldValue: null, newValue: 'Lena' })).toBe('Assignee: empty → Lena')
})
