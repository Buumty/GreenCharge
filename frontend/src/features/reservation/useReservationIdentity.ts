import { useEffect, useState } from 'react'
import { getApiErrorMessage } from '../../api/ApiError'
import { getMyReservations } from './reservationApi'
import type { ReservationResponse } from './types'

export type IdentityState =
  | { status: 'loading' }
  | { status: 'ready'; initialReservations: ReservationResponse[] }
  | { status: 'error'; message: string }

export function useReservationIdentity() {
  const [attempt, setAttempt] = useState(0)
  const [state, setState] = useState<IdentityState>({ status: 'loading' })

  useEffect(() => {
    let active = true
    void getMyReservations().then(
      (initialReservations) => {
        if (active) setState({ status: 'ready', initialReservations })
      },
      (error: unknown) => {
        if (active) setState({
          status: 'error',
          message: getApiErrorMessage(error, 'Could not connect to the reservation service.'),
        })
      },
    )
    return () => {
      active = false
    }
  }, [attempt])

  function retry() {
    setState({ status: 'loading' })
    setAttempt((previous) => previous + 1)
  }

  return { state, retry }
}
