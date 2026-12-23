import { percent } from './score.mjs'

/** The results of all meetings as a table, followed by each difference. */
export function report(all) {
  const rows = Object.entries(all).map(([name, r]) => `| ${name} | ${r.facts.found}/${r.facts.of} | ${r.facts.wrong.length} | ${r.actions.found}/${r.actions.of} | ${r.actions.extra.length} | ${r.actions.correct}/${r.actions.checked} | ${r.decisions.found}/${r.decisions.of} | ${r.decisions.extra.length} | ${r.decisions.correct}/${r.decisions.checked} | ${r.questions.filter((q) => q.ok).length}/${r.questions.length} |`)
  const sum = (pick) => Object.values(all).reduce((total, r) => total + pick(r), 0)
  const questions = Object.values(all).flatMap((r) => r.questions)
  const lines = [
    '| Meeting | Facts in the summary | Wrong claims | Tasks found | Extra tasks | Person and date correct | Decisions found | Extra decisions | Type correct | Questions correct |',
    '|---|---|---|---|---|---|---|---|---|---|', ...rows,
    `| **All** | ${percent(sum((r) => r.facts.found), sum((r) => r.facts.of))} | ${sum((r) => r.facts.wrong.length)} | ${percent(sum((r) => r.actions.found), sum((r) => r.actions.of))} | ${sum((r) => r.actions.extra.length)} | ${percent(sum((r) => r.actions.correct), sum((r) => r.actions.checked))} | ${percent(sum((r) => r.decisions.found), sum((r) => r.decisions.of))} | ${sum((r) => r.decisions.extra.length)} | ${percent(sum((r) => r.decisions.correct), sum((r) => r.decisions.checked))} | ${percent(questions.filter((q) => q.ok).length, questions.length)} |`,
    '', '## Differences', '']
  for (const [name, r] of Object.entries(all)) {
    const problems = [
      ...r.facts.missing.map((f) => `Not in the summary: ${f}`), ...r.facts.wrong.map((f) => `Wrong claim, matches: ${f}`),
      ...r.actions.missing.map((a) => `Task missing: ${a}`), ...r.actions.wrong.map((a) => `Task: ${a}`), ...r.actions.extra.map((a) => `Extra task: ${a}`),
      ...r.decisions.missing.map((d) => `Decision missing: ${d}`), ...r.decisions.wrong.map((d) => `Decision: ${d}`), ...r.decisions.extra.map((d) => `Extra decision: ${d}`),
      ...r.questions.filter((q) => !q.ok).map((q) => `Question "${q.ask}": ${q.answer}`)]
    lines.push(`**${name}**`, '', ...(problems.length ? problems.map((p) => '- ' + p.replace(/\s+/g, ' ')) : ['- None']), '')
  }
  return lines.join('\n')
}
