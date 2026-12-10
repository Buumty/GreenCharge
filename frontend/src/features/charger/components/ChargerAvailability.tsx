import { useEffect, useMemo, useState } from 'react'
import { ApiResponseError, getApiErrorMessage } from '../../../api/ApiError'
import { addHours, getLondonDate, getLondonDay, instantNanoseconds, parsePreciseInstant } from '../../../utils/dateTime'
import { ReservationForm } from '../../reservation/components/ReservationForm'
import type { ReservationDraft } from '../../reservation/reservationDraft'
import { getDaySlots, overlapsOccupied, readOccupiedIntervals } from '../availability'
import type { OccupiedInterval } from '../availability'
import { getChargerAvailability } from '../chargerApi'
import type { useChargers } from '../useChargers'
import type { ReservationResponse } from '../../reservation/types'
import { AvailabilityCalendar } from './AvailabilityCalendar'
import '../booking.css'

interface ChargerAvailabilityProps {
  draft: ReservationDraft
  identityReady: boolean
  now: number
  submitting: boolean
  locked: boolean
  chargers: ReturnType<typeof useChargers>
  revision: number
  onDraftChange: (draft: ReservationDraft) => void
  tryStartSubmission: () => boolean
  onFinishSubmission: () => void
  onCreated: () => void
  onReservationsChanged: (read?: Promise<ReservationResponse[]>) => void
}

type AvailabilityResponse =
  | { request: object; status: 'ready'; occupied: OccupiedInterval[] }
  | { request: object; status: 'error'; message: string }

export function ChargerAvailability({
  draft, identityReady, now, submitting, locked, chargers: { list: chargerList, retry: retryChargers },
  revision, onDraftChange, tryStartSubmission, onFinishSubmission, onCreated, onReservationsChanged,
}: ChargerAvailabilityProps) {
  const [selectedId, setSelectedId] = useState<number>()
  const [availabilityAttempt, setAvailabilityAttempt] = useState(0)
  const [response, setResponse] = useState<AvailabilityResponse>()
  const today = getLondonDate(now)
  const day = useMemo(() => getLondonDay(draft.date), [draft.date])
  const slots = useMemo(() => day ? getDaySlots(day) : [], [day])
  const chargers = chargerList.status === 'ready' ? chargerList.chargers : []
  const charger = chargers.find(({ id }) => id === selectedId) ?? chargers[0]
  const chargerId = charger?.id
  const request = useMemo(() => chargerId === undefined || !day ? undefined : {
    chargerId,
    start: new Date(day.start).toISOString(),
    end: new Date(addHours(day.end, 6)).toISOString(),
    attempt: availabilityAttempt,
    revision,
  }, [chargerId, day, availabilityAttempt, revision])
  const availability = response && response.request === request ? response : undefined
  const preciseStart = draft.startAt ? parsePreciseInstant(draft.startAt) : undefined
  const selectedStart = preciseStart === undefined ? undefined
    : slots.find(({ start }) => instantNanoseconds(start) === preciseStart)?.start

  useEffect(() => {
    if (!request) return
    const controller = new AbortController()
    void getChargerAvailability(request.chargerId, request.start, request.end, controller.signal).then((slots) => {
      if (controller.signal.aborted) return
      const occupied = readOccupiedIntervals(slots)
      if (!occupied) throw new ApiResponseError()
      setResponse({ request, status: 'ready', occupied })
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return
      setResponse({ request, status: 'error', message: getApiErrorMessage(error, 'Could not load availability.') })
    })
    return () => controller.abort()
  }, [request])

  function refreshAvailability() {
    setAvailabilityAttempt((previous) => previous + 1)
  }

  function changeDate(date: string) {
    const next = getLondonDay(date)
    const minimum = getLondonDay(getLondonDate(Date.now()))
    if (submitting || !next || !minimum || next.start < minimum.start || date === draft.date) return
    onDraftChange({ date, startAt: null, durationHours: draft.durationHours })
  }

  const occupied = availability?.status === 'ready' ? availability.occupied : undefined

  return (
    <section className="surface panel charger-availability" id="charger-availability"
      tabIndex={-1} aria-labelledby="availability-title">
      <div className="section-heading">
        <h2 id="availability-title">Charger availability</h2>
        <p>Find a start time and review the full charging period before booking.</p>
      </div>
      {chargerList.status === 'loading' && <p className="panel-placeholder" role="status">Loading chargers…</p>}
      {chargerList.status === 'error' && (
        <div className="panel-placeholder booking-error">
          <p role="alert">{chargerList.message}</p>
          <button type="button" className="booking-secondary" onClick={retryChargers}>Retry chargers</button>
        </div>
      )}
      {chargerList.status === 'ready' && !charger && (
        <p className="panel-placeholder" role="status">No chargers are available to book.</p>
      )}
      {draft.recommendation === 'past' && (
        <p className="panel-placeholder booking-warning" role="status">The recommended start time is in the past.</p>
      )}
      {draft.recommendation === 'off-grid' && (
        <p className="panel-placeholder booking-warning" role="status">
          The recommended start does not match a 30-minute start time. Choose a start time manually.
        </p>
      )}
      <div className="booking-layout">
        <div>
          {charger && (
            <label className="availability-charger">
              Charger
              <select value={charger.id} disabled={submitting}
                onChange={(event) => setSelectedId(Number(event.currentTarget.value))}>
                {chargers.map(({ id, name }) => <option value={id} key={id}>{name}</option>)}
              </select>
            </label>
          )}
          {request && !availability && <p className="panel-placeholder" role="status">Checking availability…</p>}
          {availability?.status === 'error' && (
            <div className="panel-placeholder booking-error">
              <p role="alert">{availability.message}</p>
              <button type="button" className="booking-secondary" disabled={submitting}
                onClick={refreshAvailability}>Retry availability</button>
            </div>
          )}
          {availability?.status === 'ready' && (
            <button type="button" className="booking-secondary" disabled={locked}
              onClick={refreshAvailability}>Refresh availability</button>
          )}
          <AvailabilityCalendar
            date={draft.date} today={today} slots={slots} occupied={occupied}
            selectedStart={selectedStart} durationHours={draft.durationHours} now={now} locked={submitting}
            onDateChange={changeDate}
            onSelect={(startAt) => onDraftChange({ date: draft.date, durationHours: draft.durationHours, startAt })}
          />
        </div>
        <ReservationForm
          charger={charger} draft={draft} selectedStart={selectedStart}
          isOccupied={occupied && ((start, end) => overlapsOccupied(occupied, start, end))}
          identityReady={identityReady} now={now} submitting={submitting} locked={locked}
          onDurationChange={(durationHours) => onDraftChange({
            ...draft,
            durationHours,
            recommendation: undefined,
          })}
          tryStartSubmission={tryStartSubmission}
          onFinishSubmission={onFinishSubmission}
          onRefreshAvailability={refreshAvailability}
          onCreated={onCreated}
          onReservationsChanged={onReservationsChanged}
        />
      </div>
    </section>
  )
}
