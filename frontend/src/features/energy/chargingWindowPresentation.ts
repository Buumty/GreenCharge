import { isCalendarDate } from './forecastPresentation'
import type { ChargingWindow } from './types'
import { formatLondonDateTime } from '../../utils/dateTime'

const isoInstant = /^(\d{4}-\d{2}-\d{2})T(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.(\d{1,9}))?)?(?:Z|[+-](?:[01]\d|2[0-3]):[0-5]\d)$/
const millisecondsPerHour = 60 * 60 * 1000

function parseInstant(value: string) {
  const match = isoInstant.exec(value)
  if (!match || !isCalendarDate(match[1])) return undefined

  const milliseconds = Date.parse(value)
  if (!Number.isFinite(milliseconds)) return undefined

  return { milliseconds, fraction: (match[2] ?? '').padEnd(9, '0') }
}

export function isChargingWindow(value: unknown, hours: number): value is ChargingWindow {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) return false

  const { from, to, durationHours, cleanEnergyPercentage } = value as Record<string, unknown>
  if (typeof from !== 'string' || typeof to !== 'string'
    || typeof durationHours !== 'number' || !Number.isInteger(durationHours)
    || durationHours < 1 || durationHours > 6 || durationHours !== hours
    || typeof cleanEnergyPercentage !== 'number' || !Number.isFinite(cleanEnergyPercentage)) {
    return false
  }

  const start = parseInstant(from)
  const end = parseInstant(to)
  return start !== undefined && end !== undefined
    && end.milliseconds - start.milliseconds === durationHours * millisecondsPerHour
    && start.fraction === end.fraction
}

export function formatChargingTime(instant: string): string {
  return formatLondonDateTime(Date.parse(instant))
}

export function formatChargingDuration(hours: number): string {
  return `${hours} ${hours === 1 ? 'hour' : 'hours'}`
}
