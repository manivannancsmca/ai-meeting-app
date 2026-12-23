import { beforeEach, expect, test, vi } from 'vitest'
import { api, setSession, setSessionEndHandler } from './client.js'

const reply = (status, body) => new Response(body ? JSON.stringify(body) : null, { status })

beforeEach(() => setSession({ accessToken: 'old', expiresInSeconds: 900 }))

test('refreshes once for parallel calls and repeats them', async () => {
  const fetchMock = vi.fn(async (url, { headers }) => {
    if (url.endsWith('/auth/refresh')) return reply(200, { accessToken: 'new' })
    return headers.Authorization === 'Bearer new' ? reply(200, { ok: true }) : reply(401)
  })
  vi.stubGlobal('fetch', fetchMock)

  const results = await Promise.all([api('/a'), api('/b')])

  expect(results).toEqual([{ ok: true }, { ok: true }])
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith('/auth/refresh'))).toHaveLength(1)
})

test('ends the session when the refresh token is rejected', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => reply(401, { detail: 'ended' })))
  const onEnd = vi.fn()
  setSessionEndHandler(onEnd)

  await expect(api('/a')).rejects.toMatchObject({ status: 401 })
  expect(onEnd).toHaveBeenCalledOnce()
})

test('exposes field errors', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => reply(400, { detail: 'bad', errors: { email: 'invalid' } })))
  await expect(api('/auth/register', { method: 'POST', body: {} })).rejects.toMatchObject({
    message: 'bad',
    fields: { email: 'invalid' },
  })
})
