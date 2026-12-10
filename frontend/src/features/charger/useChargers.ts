import { useEffect, useState } from 'react'
import { ApiResponseError, getApiErrorMessage } from '../../api/ApiError'
import { isChargerList } from './availability'
import { getChargers } from './chargerApi'
import type { ChargerResponse } from './types'

type ChargerList =
  | { status: 'loading' }
  | { status: 'ready'; chargers: ChargerResponse[] }
  | { status: 'error'; message: string }

export function useChargers() {
  const [list, setList] = useState<ChargerList>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    void getChargers(controller.signal).then((chargers) => {
      if (controller.signal.aborted) return
      if (!isChargerList(chargers)) throw new ApiResponseError()
      setList({ status: 'ready', chargers })
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return
      setList({ status: 'error', message: getApiErrorMessage(error, 'Could not load chargers.') })
    })
    return () => controller.abort()
  }, [attempt])

  function retry() {
    setList({ status: 'loading' })
    setAttempt((previous) => previous + 1)
  }

  return { list, retry }
}
