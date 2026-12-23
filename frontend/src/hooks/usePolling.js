import { useEffect } from 'react'

const POLL_MS = 2000

/** Loads again every two seconds while something is being processed. A failed request does not stop it. */
export function usePolling(active, reload) {
  useEffect(() => {
    if (!active) return
    const timer = setInterval(reload, POLL_MS)
    return () => clearInterval(timer)
  }, [active, reload])
}
