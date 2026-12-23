// Measures the quality of notes and answers with the real models. See docs/testing/evaluation.md
// node evaluation/run.mjs [--only release,office] [--url http://localhost:8090] [--notes]    --notes leaves out the questions
// node evaluation/run.mjs --again results/file.json    compares saved answers again, without the model
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { randomBytes } from 'node:crypto'
import { join } from 'node:path'
import { report } from './report.mjs'
import { itemScore, questionScore, factScore } from './score.mjs'

const here = import.meta.dirname
const option = (name, fallback) => (process.argv.includes(name) ? process.argv[process.argv.indexOf(name) + 1] : fallback)
const api = option('--url', 'http://localhost:8090') + '/api/v1'
const notesOnly = process.argv.includes('--notes')
const only = option('--only', '').split(',').filter(Boolean)
const results = join(here, 'results')
mkdirSync(results, { recursive: true })

const email = 'evaluation@example.com'
let token
let signedInAt = 0

async function signIn() {
  const file = join(results, 'account.json')
  if (!existsSync(file)) writeFileSync(file, JSON.stringify({ email, password: randomBytes(12).toString('hex'), displayName: 'Evaluation' }))
  const account = readFileSync(file, 'utf8')
  const send = (path) => fetch(api + path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: account })
  let response = await send('/auth/login')
  if (response.status === 401) response = await send('/auth/register')
  if (!response.ok) throw new Error(`Cannot sign in: ${response.status} ${await response.text()}`)
  token = (await response.json()).accessToken
  signedInAt = Date.now()
}

async function call(method, path, body) {
  if (Date.now() - signedInAt > 10 * 60_000) await signIn() // access tokens are valid for 15 minutes
  const form = body instanceof FormData
  const headers = { Authorization: 'Bearer ' + token, ...(body && !form ? { 'Content-Type': 'application/json' } : {}) }
  const request = () => fetch(api + path, { method, headers, body: form || !body ? body : JSON.stringify(body) })
  // Reading and deleting can be repeated when the computer was busy or asleep.
  const response = await request().catch(async (e) => {
    if (method !== 'GET' && method !== 'DELETE') throw e
    await sleep(20_000)
    return request()
  })
  const text = await response.text()
  if (!response.ok) throw new Error(`${method} ${path}: ${response.status} ${text}`)
  return text ? JSON.parse(text) : null
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

async function upload(name, expected) {
  const { id } = await call('POST', '/meetings', { title: expected.title, meetingDate: expected.date })
  for (const displayName of expected.people) await call('POST', `/meetings/${id}/participants`, { displayName, access: 'NONE' })
  const form = new FormData()
  form.append('file', new Blob([readFileSync(join(here, 'dataset', name + '.txt'))]), name + '.txt')
  await call('POST', `/meetings/${id}/files`, form)
  return id
}

async function waitForNotes(id) {
  for (;;) {
    const { summary, job } = await call('GET', `/meetings/${id}/summaries/current`)
    if (summary) return summary
    if (job?.status === 'FAILED') throw new Error(job.message ?? 'The notes failed')
    await sleep(3000)
  }
}

async function collect(id, expected) {
  const summary = await waitForNotes(id)
  const actions = await call('GET', `/meetings/${id}/action-items`)
  const decisions = await call('GET', `/meetings/${id}/decisions`)
  const questions = []
  for (const question of notesOnly ? [] : expected.questions) {
    const start = Date.now()
    const answer = await call('POST', '/assistant/questions', { question: question.ask, meetingId: id }).catch((e) => ({ failed: e.message }))
    const text = (answer.statements ?? []).map((s) => s.text).join(' ')
    questions.push({ ask: question.ask, text, failed: answer.failed, answer: answer.failed || text || answer.message, seconds: Math.round((Date.now() - start) / 1000) })
  }
  return { model: summary.model, summary, actions, decisions, questions }
}

function score(expected, { model, summary, actions, decisions, questions }) {
  const summaryText = [summary.objective, summary.overview, ...summary.points.map((p) => p.text)].join('\n')
  return {
    model,
    questions: questions.map((q, i) => ({ ...q, ok: !q.failed && questionScore(expected.questions[i], q.text).ok })),
    facts: factScore(expected, summaryText),
    actions: itemScore(expected.actions, expected.optionalActions, actions, ['assignee', 'due']),
    decisions: itemScore(expected.decisions, expected.optionalDecisions, decisions, ['type']),
  }
}

const expectedOf = (name) => JSON.parse(readFileSync(join(here, 'dataset', name + '.json'), 'utf8'))
const again = option('--again')
if (again) {
  const saved = JSON.parse(readFileSync(again, 'utf8'))
  console.log(report(Object.fromEntries(Object.entries(saved).map(([name, r]) => [name, score(expectedOf(name), r)]))))
  process.exit()
}

await signIn()
// Left over when an earlier run was stopped.
for (const { id } of (await call('GET', '/meetings')).items) await call('DELETE', `/meetings/${id}`)
const names = readdirSync(join(here, 'dataset')).filter((f) => f.endsWith('.json')).map((f) => f.slice(0, -5)).filter((n) => !only.length || only.includes(n))
const meetings = []
const collected = {}
const all = {}
const start = Date.now()
try {
  for (const name of names) {
    const expected = expectedOf(name)
    meetings.push({ name, expected, id: await upload(name, expected) })
  }
  for (const { name, expected, id } of meetings) {
    collected[name] = await collect(id, expected)
    all[name] = score(expected, collected[name])
    console.log(`${name}: done after ${Math.round((Date.now() - start) / 60_000)} minutes`)
  }
} finally {
  for (const { id } of meetings) await call('DELETE', `/meetings/${id}`)
}
const stamp = new Date().toISOString().slice(0, 16).replace(/[:T]/g, '-')
const text = `# Evaluation ${stamp}\n\nModel: ${Object.values(all)[0]?.model}. Time: ${Math.round((Date.now() - start) / 60_000)} minutes.\n\n${report(all)}`
writeFileSync(join(results, stamp + '.md'), text)
writeFileSync(join(results, stamp + '.json'), JSON.stringify(collected, null, 2))
console.log(text)
