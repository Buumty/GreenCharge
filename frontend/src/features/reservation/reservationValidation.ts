import { addHours, instantNanoseconds, parsePreciseInstant } from '../../utils/dateTime'
import type { ReservationResponse } from './types'

export function isReservationResponse(value: unknown): value is ReservationResponse {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) return false
  const { id, chargerId, startAt, endAt, durationHours } = value as Record<string, unknown>
  if (![id, chargerId].every((id) => typeof id === 'number' && Number.isSafeInteger(id) && id > 0)
    || typeof startAt !== 'string' || typeof endAt !== 'string'
    || typeof durationHours !== 'number' || !Number.isInteger(durationHours)
    || durationHours < 1 || durationHours > 6) return false

  const start = parsePreciseInstant(startAt)
  const end = parsePreciseInstant(endAt)
  return start !== undefined && end !== undefined
    && end - start === instantNanoseconds(addHours(0, durationHours))
}

export function isReservationList(value: unknown): value is ReservationResponse[] {
  return Array.isArray(value) && value.every(isReservationResponse)
    && new Set(value.map(({ id }) => id)).size === value.length
}
