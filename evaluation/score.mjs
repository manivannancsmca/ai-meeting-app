// Compares results with the expected ones by words. Words are regular expressions, and all of a list must be there.
const has = (words, text) => words.every((word) => new RegExp(word, 'is').test(text))
const textOf = (item) => `${item.title}. ${item.description ?? ''}`

export const percent = (part, all) => (all ? Math.round((100 * part) / all) + '%' : '-')

/** Each expected item takes one result at most, so that one vague entry cannot count for several. */
export function itemScore(expected, optional = [], items, details) {
  const free = new Set(items)
  const result = { of: expected.length, found: 0, checked: 0, correct: 0, missing: [], wrong: [], extra: [] }
  for (const want of expected) {
    // The title says what an item is about. The description often mentions other subjects.
    const match = [...free].find((item) => has(want.words, item.title)) ?? [...free].find((item) => has(want.words, textOf(item)))
    if (!match) {
      result.missing.push(want.name)
      continue
    }
    free.delete(match)
    result.found++
    for (const detail of details) {
      const actual = String((detail === 'due' ? match.dueDate : match[detail]) ?? null)
      result.checked++
      if (String(want[detail]).split('|').includes(actual)) result.correct++
      else result.wrong.push(`"${match.title}" has ${detail} ${actual}, expected ${want[detail]}`)
    }
  }
  result.extra = [...free].filter((item) => !optional.some((word) => has([word], textOf(item)))).map((item) => item.title + (item.type ? ` (${item.type})` : ''))
  return result
}

export function factScore(expected, text) {
  const facts = Object.entries(expected.facts)
  const missing = facts.filter(([, words]) => !text.split('\n').some((line) => has(words, line))).map(([name]) => name)
  return { of: facts.length, found: facts.length - missing.length, missing, wrong: expected.forbidden.filter((word) => has([word], text)) }
}

/** @param text the statements of the answer, empty when the assistant found nothing */
export function questionScore(question, text) {
  if (!text) return { ok: Boolean(question.none || question.orNone) }
  return { ok: !question.none && has(question.words, text) }
}
