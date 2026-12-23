import { expect, test } from 'vitest'
import { jobLabel } from './jobs.js'

test('shows the percentage while a job is running', () => {
  expect(jobLabel({ status: 'RUNNING', progress: 45 })).toBe('45%')
  expect(jobLabel({ status: 'RUNNING', progress: null })).toBe('0%')
  expect(jobLabel({ status: 'QUEUED', progress: 45 })).toBe('Waiting')
  expect(jobLabel({ status: 'COMPLETED', progress: null })).toBe('Ready')
})
