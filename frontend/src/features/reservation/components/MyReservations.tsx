import { useEffect, useMemo, useRef, useState } from 'react'
import { ApiError, ApiNetworkError, ApiResponseError, getApiErrorMessage } from '../../../api/ApiError'
import type { ChargerResponse } from '../../charger/types'
import { cancelReservation, getMyReservations } from '../reservationApi'
import { isReservationList } from '../reservationValidation'
import type { ReservationResponse } from '../types'
import type { IdentityState } from '../useReservationIdentity'
import { ReservationCard } from './ReservationCard'
import '../reservation.css'

interface MyReservationsProps {
  identity: IdentityState
  onRetry: () => void
  now: number
  chargers?: ChargerResponse[]
  locked: boolean
  revision: number
  revisionRead?: Promise<ReservationResponse[]>
  tryStartCancellation: () => boolean
  onFinishCancellation: () => void
  onReservationsChanged: (read?: Promise<ReservationResponse[]>) => void
}

type ListResult =
  | { status: 'ready'; reservations: ReservationResponse[] }
  | { status: 'error'; message: string }

type CancellationFeedback =
  | { status: 'success'; id: number }
  | { status: 'notice' | 'error'; message: string }

const unknownCancellation = 'We could not confirm whether your reservation was cancelled.'

function readList(value: unknown): ListResult {
  return isReservationList(value)
    ? { status: 'ready', reservations: value }
    : { status: 'error', message: new ApiResponseError().message }
}

export function MyReservations({
  identity, onRetry, now, chargers, locked, revision, revisionRead,
  tryStartCancellation, onFinishCancellation, onReservationsChanged,
}: MyReservationsProps) {
  const [manualRefresh, setManualRefresh] = useState<{ revision: number }>()
  const [result, setResult] = useState<{ request: object; list: ListResult }>()
  const [confirmation, setConfirmation] = useState<number>()
  const [cancelling, setCancelling] = useState<number>()
  const [feedback, setFeedback] = useState<CancellationFeedback>()
  const heading = useRef<HTMLHeadingElement>(null)
  const initialReservations = identity.status === 'ready' ? identity.initialReservations : undefined
  const initial = useMemo(() => initialReservations && readList(initialReservations), [initialReservations])
  const manual = manualRefresh?.revision === revision ? manualRefresh : undefined
  const request = useMemo(() => initial && (revision > 0 || manual)
    ? { read: manual ? undefined : revisionRead }
    : undefined, [initial, revision, revisionRead, manual])
  const list = request ? (result?.request === request ? result.list : undefined) : initial

  useEffect(() => {
    if (!request) return
    const controller = new AbortController()
    const read = request.read ?? getMyReservations(controller.signal)
    void read.then(
      (reservations) => {
        if (!controller.signal.aborted) setResult({ request, list: readList(reservations) })
      },
      (error: unknown) => {
        if (!controller.signal.aborted) setResult({ request, list: {
          status: 'error',
          message: getApiErrorMessage(error, 'Could not load your reservations.'),
        } })
      },
    )
    return () => controller.abort()
  }, [request])

  function refresh() {
    setConfirmation(undefined)
    setManualRefresh({ revision })
  }

  async function confirmCancellation(id: number) {
    if (identity.status !== 'ready' || locked || confirmation !== id || list?.status !== 'ready'
      || !list.reservations.some((reservation) => reservation.id === id) || !tryStartCancellation()) return

    heading.current?.focus()
    setConfirmation(undefined)
    setCancelling(id)
    setFeedback(undefined)
    try {
      await cancelReservation(id)
      setFeedback({ status: 'success', id })
      onReservationsChanged()
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) {
        setFeedback({ status: 'notice', message: 'This reservation is no longer available.' })
        onReservationsChanged()
      } else if (error instanceof ApiNetworkError || error instanceof ApiResponseError
        || (error instanceof ApiError && error.status >= 500 && error.status <= 599)) {
        setFeedback({ status: 'notice', message: unknownCancellation })
        const read = getMyReservations()
        onReservationsChanged(read)
        try {
          const reservations = await read
          if (isReservationList(reservations) && !reservations.some((reservation) => reservation.id === id)) {
            setFeedback({ status: 'notice', message: `${unknownCancellation} It is no longer visible in My reservations.` })
          }
        } catch {
          // The list reports the read error. The cancellation outcome is still uncertain.
        }
      } else {
        setFeedback({ status: 'error', message: getApiErrorMessage(error, 'Could not cancel the reservation.') })
      }
    } finally {
      setCancelling(undefined)
      onFinishCancellation()
    }
  }

  const previous = result ? result.list : initial
  const displayed = list?.status === 'ready' ? list.reservations
    : !list && previous?.status === 'ready'
      ? previous.reservations.filter(({ id }) => feedback?.status !== 'success' || id !== feedback.id)
      : []
  const chargerNames = new Map(chargers?.map(({ id, name }) => [id, name]))

  return (
    <section className="surface panel reservations" id="reservations" aria-labelledby="reservations-title" tabIndex={-1}>
      <div className="reservations-heading">
        <h2 id="reservations-title" tabIndex={-1} ref={heading}>My reservations</h2>
        {identity.status === 'ready' && list?.status !== 'error' && (
          <button type="button" className="reservation-button" disabled={locked} onClick={refresh}>Refresh</button>
        )}
      </div>
      {identity.status === 'loading' && <p className="panel-placeholder" role="status">Connecting to the reservation service…</p>}
      {identity.status === 'error' && (
        <div className="reservation-feedback reservation-error">
          <p role="alert">{identity.message}</p>
          <button type="button" className="reservation-retry" onClick={onRetry}>Retry connection</button>
        </div>
      )}
      {feedback && (
        <p className={`reservation-feedback reservation-feedback-${feedback.status}`}
          role={feedback.status === 'error' ? 'alert' : 'status'}>
          {feedback.status === 'success' ? `Reservation #${feedback.id} cancelled.` : feedback.message}
        </p>
      )}
      {identity.status === 'ready' && !list && <p role="status">
        {previous?.status === 'ready' ? 'Refreshing reservations…' : 'Loading reservations…'}
      </p>}
      {list?.status === 'error' && (
        <div className="reservation-feedback reservation-error">
          <p role="alert">Your reservations could not be updated. {list.message}</p>
          <button type="button" className="reservation-button" disabled={locked} onClick={refresh}>Retry</button>
        </div>
      )}
      {list?.status === 'ready' && displayed.length === 0 && (
        <p className="panel-placeholder" role="status">No reservations yet.</p>
      )}
      {displayed.length > 0 && (
        <ul className="reservation-list">
          {displayed.map((reservation) => (
            <li key={reservation.id}>
              <ReservationCard reservation={reservation}
                chargerName={chargerNames.get(reservation.chargerId) ?? `Charger #${reservation.chargerId}`}
                now={now} locked={locked || list?.status !== 'ready'}
                confirming={confirmation === reservation.id && list?.status === 'ready'}
                cancelling={cancelling === reservation.id}
                onAsk={() => setConfirmation(reservation.id)}
                onKeep={() => setConfirmation(undefined)}
                onConfirm={() => void confirmCancellation(reservation.id)}
              />
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
