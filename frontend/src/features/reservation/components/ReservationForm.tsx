import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError, ApiNetworkError, ApiResponseError, getApiErrorMessage } from '../../../api/ApiError'
import { addHours, formatLondonDateTime, isPast, parsePreciseInstant } from '../../../utils/dateTime'
import { createReservation, getMyReservations } from '../reservationApi'
import type { ReservationDraft } from '../reservationDraft'
import { isReservationResponse } from '../reservationValidation'
import type { CreateReservationRequest, ReservationResponse } from '../types'

interface ReservationFormProps {
  charger?: { id: number; name: string }
  draft: ReservationDraft
  selectedStart?: number
  isOccupied?: (start: number, end: number) => boolean
  identityReady: boolean
  now: number
  submitting: boolean
  locked: boolean
  onDurationChange: (hours: number) => void
  tryStartSubmission: () => boolean
  onFinishSubmission: () => void
  onRefreshAvailability: () => void
  onCreated: () => void
  onReservationsChanged: (read?: Promise<ReservationResponse[]>) => void
}

type SubmissionFeedback =
  | { kind: 'created'; reservation: ReservationResponse; chargerName: string; recovered: boolean }
  | { kind: 'error'; message: string }

const durations = [1, 2, 3, 4, 5, 6]
const unknownOutcome = 'We could not confirm whether your reservation was created. Check your reservations before trying again.'

function matchesReservationRequest(value: unknown, request: CreateReservationRequest): value is ReservationResponse {
  return isReservationResponse(value) && value.chargerId === request.chargerId
    && value.durationHours === request.durationHours
    && parsePreciseInstant(value.startAt) === parsePreciseInstant(request.startAt)
}

function formatDuration(hours: number): string {
  return `${hours} ${hours === 1 ? 'hour' : 'hours'}`
}

function formatConfirmedTime(instant: string): string {
  return formatLondonDateTime(Number(parsePreciseInstant(instant)! / 1_000_000n))
}

export function ReservationForm({
  charger, draft, selectedStart, isOccupied, identityReady, now, submitting, locked,
  onDurationChange, tryStartSubmission, onFinishSubmission, onRefreshAvailability, onCreated,
  onReservationsChanged,
}: ReservationFormProps) {
  const [feedback, setFeedback] = useState<SubmissionFeedback>()
  const inFlight = useRef(false)
  const { durationHours, startAt, recommendation } = draft
  const validDuration = durations.includes(durationHours)
  const end = selectedStart === undefined || !validDuration ? undefined : addHours(selectedStart, durationHours)
  const conflict = selectedStart !== undefined && end !== undefined && isOccupied?.(selectedStart, end)
  const past = selectedStart !== undefined && selectedStart < now
  const canSubmit = Boolean(charger && startAt && selectedStart !== undefined && end !== undefined
    && validDuration && isOccupied && !past && !conflict && identityReady && !locked)

  function showCreated(reservation: ReservationResponse, chargerName: string, recovered: boolean) {
    setFeedback({ kind: 'created', reservation, chargerName, recovered })
    onCreated()
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (inFlight.current || locked || !identityReady || !charger || !startAt || !validDuration
      || selectedStart === undefined || end === undefined || !isOccupied) return
    if (isPast(selectedStart)) {
      setFeedback({ kind: 'error', message: 'The selected start time is in the past.' })
      return
    }
    if (isOccupied(selectedStart, end) || !tryStartSubmission()) return

    const request = { chargerId: charger.id, startAt, durationHours }
    inFlight.current = true
    setFeedback(undefined)
    try {
      const reservation = await createReservation(request)
      if (!matchesReservationRequest(reservation, request)) throw new ApiResponseError()
      showCreated(reservation, charger.name, false)
      onReservationsChanged()
    } catch (error) {
      if (error instanceof ApiNetworkError || error instanceof ApiResponseError
        || (error instanceof ApiError && error.status >= 500 && error.status <= 599)) {
        setFeedback({ kind: 'error', message: unknownOutcome })
        const read = getMyReservations()
        onReservationsChanged(read)
        try {
          const reservations = await read
          const match = Array.isArray(reservations)
            && reservations.find((reservation) => matchesReservationRequest(reservation, request))
          if (match) showCreated(match, charger.name, true)
        } catch {
          setFeedback({ kind: 'error', message: `${unknownOutcome} We could not refresh your reservations.` })
        }
      } else {
        setFeedback({ kind: 'error', message: getApiErrorMessage(error, 'Could not create the reservation.') })
        if (error instanceof ApiError && error.status === 409) onRefreshAvailability()
      }
    } finally {
      inFlight.current = false
      onFinishSubmission()
    }
  }

  return (
    <form className="booking-form" onSubmit={submit}>
      <fieldset className="booking-details" disabled={locked}>
        <legend>Reservation details</legend>
        <label className="booking-duration">
          Duration
          <select value={durationHours} onChange={(event) => onDurationChange(Number(event.currentTarget.value))}>
            {durations.map((hours) => <option value={hours} key={hours}>{formatDuration(hours)}</option>)}
          </select>
        </label>
        <dl className="booking-summary">
          <div><dt>Charger</dt><dd>{charger?.name ?? 'Not selected'}</dd></div>
          <div><dt>Time zone</dt><dd>Europe/London</dd></div>
          <div><dt>Start</dt><dd>{selectedStart === undefined ? 'Not selected' : formatLondonDateTime(selectedStart)}</dd></div>
          <div><dt>End</dt><dd>{end === undefined ? 'Not selected' : formatLondonDateTime(end)}</dd></div>
        </dl>
        {recommendation === 'selected' && !conflict && !past && (
          <p>Recommended time selected. Check the charger and confirm to reserve it.</p>
        )}
        {past && <p className="booking-warning">The selected start time is in the past.</p>}
        {conflict && <p className="booking-warning" role="status">
          {recommendation === 'selected'
            ? 'The recommended window overlaps a reservation for this charger.'
            : 'The selected period overlaps an existing reservation.'}
        </p>}
        {!identityReady && <p>Connect to the reservation service in My reservations before booking.</p>}
        <button className="booking-action" type="submit" disabled={!canSubmit}>
          {submitting ? 'Submitting…' : 'Confirm reservation'}
        </button>
      </fieldset>
      {submitting && <p className="visually-hidden" role="status">Submitting reservation…</p>}
      {feedback?.kind === 'error' && <p className="panel-placeholder booking-error" role="alert">{feedback.message}</p>}
      {feedback?.kind === 'created' && (
        <div className="booking-confirmation" role="status">
          <h3>{feedback.recovered ? 'Matching reservation found' : 'Reservation confirmed'}</h3>
          {feedback.recovered && <p>We could not confirm the submission response. Your reservations contain a matching booking.</p>}
          <dl className="booking-summary">
            <div><dt>Reservation</dt><dd>#{feedback.reservation.id}</dd></div>
            <div><dt>Charger</dt><dd>{feedback.chargerName}</dd></div>
            <div><dt>Start</dt><dd>{formatConfirmedTime(feedback.reservation.startAt)}</dd></div>
            <div><dt>End</dt><dd>{formatConfirmedTime(feedback.reservation.endAt)}</dd></div>
            <div><dt>Duration</dt><dd>{formatDuration(feedback.reservation.durationHours)}</dd></div>
          </dl>
        </div>
      )}
    </form>
  )
}
