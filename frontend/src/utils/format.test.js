import { expect, test } from 'vitest'
import { formatBudget, formatDate, formatSize, formatTime, initials, todayIso } from './format.js'

test('formats values for people', () => {
  expect(formatDate('2026-12-01')).toBe('December 1, 2026')
  expect(todayIso(new Date(2026, 0, 5, 0, 30))).toBe('2026-01-05')
  expect(formatTime(65_900)).toBe('01:05')
  expect(formatTime(3_600_000)).toBe('1:00:00')
  expect(formatSize(1536)).toBe('2 KB')
  expect(initials(' Ananda  Faris Putra')).toBe('AF')
})

test('shows what is left of the AI budget', () => {
  const startsAgainAt = new Date(2026, 11, 24, 5, 30).toISOString()
  const text = (limit, used) => formatBudget({ limit, used, startsAgainAt })?.replace(/\s/g, ' ')
  expect(text(500_000, 18_766)).toBe('AI budget: 96% left (481,234 of 500,000 tokens). Full again at 5:30 AM.')
  expect(text(500_000, 501_000)).toContain('0% left (0 of 500,000 tokens)')
  expect(text(0, 1000)).toBeUndefined()
})
