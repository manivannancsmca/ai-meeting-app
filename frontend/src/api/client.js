// The only place that talks HTTP. The access token lives in memory, never in localStorage,
// so an injected script cannot read it from storage.
let accessToken = null
let expiresAt = 0
let refreshing = null
let onSessionEnd = () => {}

export class ApiError extends Error {
  constructor(status, problem) {
    super(problem?.detail || 'The server could not be reached. Please try again.')
    this.status = status
    this.fields = problem?.errors || {}
  }
}

/** Stores the token of a session returned by the server, or clears it with null. */
export function setSession(session) {
  accessToken = session?.accessToken ?? null
  expiresAt = session ? Date.now() + session.expiresInSeconds * 1000 : 0
}

export function setSessionEndHandler(handler) {
  onSessionEnd = handler
}

async function send(path, { method = 'GET', body } = {}) {
  const headers = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`

  let response
  try {
    response = await fetch(`/api/v1${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0)
  }
  const text = await response.text()
  let data = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    // For example an HTML error page from a proxy.
  }
  if (!response.ok) throw new ApiError(response.status, data)
  return data
}

/**
 * Gets a new access token using the refresh cookie. A refresh token works only once, so calls
 * are shared inside a tab and queued across tabs.
 */
export function refreshSession() {
  if (!refreshing) {
    const run = () => {
      setSession(null)
      return send('/auth/refresh', { method: 'POST' })
    }
    const request = navigator.locks ? navigator.locks.request('refresh-session', run) : run()
    refreshing = request
      .then((session) => {
        setSession(session)
        return session
      })
      .finally(() => {
        refreshing = null
      })
  }
  return refreshing
}

/** Calls the API and, if the access token has expired, refreshes it and tries once more. */
export async function api(path, options) {
  try {
    return await send(path, options)
  } catch (error) {
    if (error.status !== 401 || path.startsWith('/auth/')) throw error
    try {
      await refreshSession()
    } catch (refreshError) {
      if (refreshError.status === 401) onSessionEnd()
      throw refreshError
    }
    return send(path, options)
  }
}

/** Uploads one file and reports progress from 0 to 1. fetch cannot report upload progress. */
export async function upload(path, file, onProgress, fields = {}) {
  // Refresh first when needed: repeating a large upload after a 401 would be wasteful.
  if (Date.now() > expiresAt - 60_000) await refreshSession()
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest()
    request.open('POST', `/api/v1${path}`)
    request.setRequestHeader('Authorization', `Bearer ${accessToken}`)
    request.responseType = 'json'
    request.upload.onprogress = (e) => e.lengthComputable && onProgress(e.loaded / e.total)
    request.onload = () =>
      request.status < 300 ? resolve(request.response) : reject(new ApiError(request.status, request.response))
    request.onerror = () => reject(new ApiError(0))
    const form = new FormData()
    form.append('file', file)
    for (const [name, value] of Object.entries(fields)) form.append(name, value)
    request.send(form)
  })
}
