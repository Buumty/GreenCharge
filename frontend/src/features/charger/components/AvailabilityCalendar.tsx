import { useId, useState } from 'react'
import { addHours, formatLondonClock, getLondonDay, shiftCalendarDate } from '../../../utils/dateTime'
import { overlapsOccupied } from '../availability'
import type { DaySlot, OccupiedInterval } from '../availability'

interface AvailabilityCalendarProps {
  date: string
  today: string
  slots: DaySlot[]
  occupied?: OccupiedInterval[]
  selectedStart?: number
  durationHours: number
  now: number
  locked: boolean
  onDateChange: (date: string) => void
  onSelect: (startAt: string) => void
}

const slotLabels = {
  available: 'Available',
  reserved: 'Reserved',
  past: 'Past',
  'selected-start': 'Selected start',
  'selected-period': 'Selected period',
  unavailable: 'Unavailable',
}

export function AvailabilityCalendar({
  date, today, slots, occupied, selectedStart, durationHours, now, locked, onDateChange, onSelect,
}: AvailabilityCalendarProps) {
  const [showPast, setShowPast] = useState(false)
  const slotsId = useId()
  const previous = shiftCalendarDate(date, -1)
  const next = shiftCalendarDate(date, 1)
  const previousDay = previous && getLondonDay(previous)
  const todayStart = getLondonDay(today)?.start
  const canGoBack = previousDay && todayStart !== undefined && previousDay.start >= todayStart
  const futureSlots = slots.filter((slot) => slot.start >= now)
  const pastCount = slots.length - futureSlots.length
  const selectedEnd = selectedStart === undefined ? undefined : addHours(selectedStart, durationHours)

  return (
    <div className="availability-calendar">
      <fieldset className="availability-date" disabled={locked}>
        <legend>Date in Europe/London</legend>
        <div className="availability-date-controls">
          <button type="button" className="booking-secondary" aria-label="Previous day" disabled={!canGoBack}
            onClick={() => { if (previous) onDateChange(previous) }}>
            <span className="availability-day-arrow" aria-hidden="true">←</span>
            <span className="availability-day-label">Previous day</span>
          </button>
          <input type="date" aria-label="Reservation date" min={today} value={date}
            onChange={(event) => onDateChange(event.currentTarget.value)} />
          <button type="button" className="booking-secondary" aria-label="Next day" disabled={!next}
            onClick={() => { if (next) onDateChange(next) }}>
            <span className="availability-day-arrow" aria-hidden="true">→</span>
            <span className="availability-day-label">Next day</span>
          </button>
        </div>
      </fieldset>
      <div className="availability-slot-heading">
        <h3>Start time</h3>
        <p>Choose a start time from the 30-minute grid.</p>
        <ul className="availability-legend" aria-label="Availability legend">
          {Object.entries(slotLabels).map(([state, label]) => (
            <li className={`slot-${state}`} key={state}>{label}</li>
          ))}
        </ul>
      </div>
      {pastCount > 0 && (
        <button type="button" className="booking-secondary availability-past-toggle" disabled={locked}
          aria-expanded={showPast} aria-controls={slotsId} onClick={() => setShowPast((previous) => !previous)}>
          {showPast ? 'Hide' : 'Show'} past time slots ({pastCount})
        </button>
      )}
      {pastCount > 0 && futureSlots.length === 0 && (
        <p className="panel-placeholder" role="status">All start times for this day have passed. Choose the next day.</p>
      )}
      <ul className="availability-slots" id={slotsId} aria-label="30-minute start times">
        {(showPast ? slots : futureSlots).map((slot) => {
          const selected = slot.start === selectedStart
          const inPeriod = selectedStart !== undefined && selectedEnd !== undefined
            && slot.start > selectedStart && slot.start < selectedEnd
          const state = slot.start < now ? 'past'
            : !occupied ? 'unavailable'
            : overlapsOccupied(occupied, slot.start, slot.end) ? 'reserved'
            : selected ? 'selected-start'
            : inPeriod ? 'selected-period' : 'available'
          return (
            <li key={slot.startAt}>
              <button
                type="button"
                className={`availability-slot slot-${state}`}
                aria-pressed={selected}
                disabled={locked || state === 'past' || state === 'unavailable' || state === 'reserved'}
                onClick={() => onSelect(slot.startAt)}
              >
                <time dateTime={slot.startAt}>{formatLondonClock(slot.start)}</time>
                <span>{slotLabels[state]}</span>
              </button>
            </li>
          )
        })}
      </ul>
    </div>
  )
}
