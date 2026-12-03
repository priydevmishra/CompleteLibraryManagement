import { useCallback, useEffect, useRef, useState } from 'react'

/**
 * Runs an async loader and keeps {data, loading, error} for it.
 * The loader re-runs when `deps` change; `reload()` runs it again on demand.
 * Responses that come back after a newer request started are ignored.
 */
export function useAsync(loader, deps = []) {
  const [state, setState] = useState({ data: null, loading: true, error: null })
  const requestId = useRef(0)

  // eslint-disable-next-line react-hooks/exhaustive-deps
  const run = useCallback(loader, deps)

  const reload = useCallback(async () => {
    const id = ++requestId.current
    setState((s) => ({ ...s, loading: true, error: null }))
    try {
      const data = await run()
      if (id === requestId.current) setState({ data, loading: false, error: null })
    } catch (error) {
      if (id === requestId.current) setState((s) => ({ ...s, loading: false, error }))
    }
  }, [run])

  useEffect(() => {
    reload()
  }, [reload])

  const setData = useCallback((updater) => {
    setState((s) => ({ ...s, data: typeof updater === 'function' ? updater(s.data) : updater }))
  }, [])

  return { ...state, reload, setData }
}
