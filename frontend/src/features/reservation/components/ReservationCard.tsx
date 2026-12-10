import { useEffect, useRef } from 'react'
import { formatLondonDateTime, instantNanoseconds, parsePreciseInstant } from '../../../utils/dateTime'
import type { ReservationResponse } from '../types'

interface ReservationCardProps {
  reservation: ReservationResponse
  chargerName: string
  now: number
  locked: boolean
  confirming: boolean
  cancelling: boolean
  onAsk: () => void
  onKeep: () => void
  onConfirm: () => void
}

export function ReservationCard({
  reservation, chargerName, now, locked, confirming, cancelling, onAsk, onKeep, onConfirm,
}: ReservationCardProps) {
  const { id, startAt, endAt, durationHours } = reservation
  const start = parsePreciseInstant(startAt)!
  const end = parsePreciseInstant(endAt)!
  const moment = instantNanoseconds(now)
  const status = moment < start ? 'Upcoming' : moment < end ? 'In progress' : 'Completed'
  const cancel = useRef<HTMLButtonElement>(null)
  const keep = useRef<HTMLButtonElement>(null)
  const returnFocus = useRef(false)

  useEffect(() => {
    if (confirming) keep.current?.focus()
    else if (returnFocus.current) {
      returnFocus.current = false
      cancel.current?.focus()
    }
  }, [confirming])

  return (
    <article className="reservation-card" aria-labelledby={`reservation-${id}-title`}>
      <header className="reservation-card-header">
        <div>
          <h3 id={`reservation-${id}-title`}>{chargerName}</h3>
          <p>Reservation #{id}</p>
        </div>
        <span className="reservation-status">{status}</span>
      </header>
      <dl className="reservation-details">
        <div><dt>Start</dt><dd><time dateTime={startAt}>{formatLondonDateTime(Number(start / 1_000_000n))}</time></dd></div>
        <div><dt>End</dt><dd><time dateTime={endAt}>{formatLondonDateTime(Number(end / 1_000_000n))}</time></dd></div>
        <div><dt>Duration</dt><dd>{durationHours} {durationHours === 1 ? 'hour' : 'hours'}</dd></div>
        <div><dt>Time zone</dt><dd>Europe/London</dd></div>
      </dl>
      {cancelling ? <p role="status">Cancelling…</p> : confirming ? (
        <div className="reservation-confirmation" role="group" aria-labelledby={`reservation-${id}-confirm`}>
          <p id={`reservation-${id}-confirm`}>Are you sure you want to cancel this reservation?</p>
          <div className="reservation-actions">
            <button type="button" className="reservation-button" ref={keep} disabled={locked} onClick={() => {
              returnFocus.current = true
              onKeep()
            }}>Keep reservation</button>
            <button type="button" className="reservation-button reservation-button-danger" disabled={locked}
              onClick={onConfirm}>Confirm cancellation</button>
          </div>
        </div>
      ) : (
        <button type="button" className="reservation-button" disabled={locked} ref={cancel}
          aria-label={`Cancel reservation #${id}`} onClick={onAsk}>Cancel reservation</button>
      )}
    </article>
  )
}
