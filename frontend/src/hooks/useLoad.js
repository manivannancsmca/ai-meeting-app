import { useCallback, useEffect, useRef, useState } from 'react'

/** Loads data when `deps` change. Answers that arrive after a newer request are ignored. */
export function useLoad(load, deps) {
  const [state, setState] = useState({ data: undefined, error: null })
  const latest = useRef(0)

  // eslint-disable-next-line react-hooks/exhaustive-deps
  const reload = useCallback(async () => {
    const request = ++latest.current
    try {
      const data = await load()
      if (request === latest.current) setState({ data, error: null })
    } catch (error) {
      if (request === latest.current) setState((old) => ({ data: old.data, error }))
    }
  }, deps)

  useEffect(() => {
    reload()
    return () => {
      latest.current++
    }
  }, [reload])

  return { ...state, loading: state.data === undefined && !state.error, reload }
}
