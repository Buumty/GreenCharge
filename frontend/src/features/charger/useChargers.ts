import { useEffect, useState } from 'react'
import { isChargerList } from './availability'
import { getChargers } from './chargerApi'
import type { ChargerResponse } from './types'

type ChargerList =
  | { status: 'loading' }
  | { status: 'ready'; chargers: ChargerResponse[] }
  | { status: 'error' }

const probeIntervalMs = 10_000
const maxProbes = 10

export function useChargers() {
  const [list, setList] = useState<ChargerList>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let controller: AbortController | undefined
    let probes = 0

    async function probe() {
      controller?.abort()
      if (probes === maxProbes) {
        setList({ status: 'error' })
        return
      }

      probes += 1
      controller = new AbortController()
      const { signal } = controller
      timer = window.setTimeout(probe, probeIntervalMs)

      let chargers: unknown
      try {
        chargers = await getChargers(signal)
      } catch {
        return
      }
      if (signal.aborted || !isChargerList(chargers)) return

      window.clearTimeout(timer)
      setList({ status: 'ready', chargers })
    }

    // Let StrictMode discard its first effect before starting the request.
    let timer = window.setTimeout(probe, 0)
    return () => {
      window.clearTimeout(timer)
      controller?.abort()
    }
  }, [attempt])

  function retry() {
    setList({ status: 'loading' })
    setAttempt((previous) => previous + 1)
  }

  return { list, retry }
}
