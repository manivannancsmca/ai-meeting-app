/** Dates come as "2026-12-01". Reading them as local dates avoids showing the day before. */
export function formatDate(isoDate) {
  const [year, month, day] = isoDate.split('-').map(Number)
  return new Date(year, month - 1, day).toLocaleDateString('en-US', { year: 'numeric', month: 'long', day: 'numeric' })
}

export function todayIso(now = new Date()) {
  const two = (n) => String(n).padStart(2, '0')
  return `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())}`
}

/** A moment from the server in the user's time zone, for example "Dec 23, 2026, 2:05 PM". */
export const formatDateTime = (instant) => new Date(instant).toLocaleString('en-US', { dateStyle: 'medium', timeStyle: 'short' })

export function formatTime(ms) {
  const total = Math.floor(ms / 1000)
  const two = (n) => String(n).padStart(2, '0')
  const hours = Math.floor(total / 3600)
  const rest = `${two(Math.floor((total % 3600) / 60))}:${two(total % 60)}`
  return hours ? `${hours}:${rest}` : rest
}

export function formatSize(bytes) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 ** 2) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / 1024 ** 2).toFixed(1)} MB`
}

export const initials = (name) =>
  name.trim().split(/\s+/).slice(0, 2).map((word) => word[0]).join('').toUpperCase()

/** "en" becomes "English". */
export function formatLanguage(code) {
  try {
    return new Intl.DisplayNames('en', { type: 'language' }).of(code)
  } catch {
    return code
  }
}

/** What is left of the AI budget of today, or null when there is no limit. The time is in the user's time zone. */
export function formatBudget({ limit, used, startsAgainAt }) {
  if (!limit) return null
  const left = Math.max(0, limit - used)
  const number = (n) => n.toLocaleString('en-US')
  const time = new Date(startsAgainAt).toLocaleTimeString('en-US', { timeStyle: 'short' })
  return `AI budget: ${Math.floor((100 * left) / limit)}% left (${number(left)} of ${number(limit)} tokens). Full again at ${time}.`
}
