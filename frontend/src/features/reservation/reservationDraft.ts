import { getLondonDate, getLondonDay, halfHour, instantNanoseconds, parsePreciseInstant } from '../../utils/dateTime'

export interface ReservationDraft {
  date: string
  startAt: string | null
  durationHours: number
  recommendation?: 'selected' | 'past' | 'off-grid'
}

export function draftFromRecommendation(
  current: ReservationDraft,
  startAt: string,
  durationHours: number,
  now: number,
): ReservationDraft {
  const preciseStart = parsePreciseInstant(startAt)
  if (preciseStart === undefined) {
    return { ...current, durationHours, startAt: null, recommendation: 'off-grid' }
  }
  if (preciseStart < instantNanoseconds(now)) {
    return { ...current, durationHours, startAt: null, recommendation: 'past' }
  }

  const start = Number(preciseStart / 1_000_000n)
  const date = getLondonDate(start)
  const day = getLondonDay(date)
  if (!day || start < day.start || start >= day.end || (start - day.start) % halfHour !== 0
    || preciseStart !== instantNanoseconds(start)) {
    return { date, durationHours, startAt: null, recommendation: 'off-grid' }
  }
  return { date, durationHours, startAt, recommendation: 'selected' }
}
