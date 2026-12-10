import { getLondonDay, halfHour, instantNanoseconds, parsePreciseInstant } from '../../utils/dateTime'
import type { ChargerResponse } from './types'

export interface DaySlot {
  startAt: string
  start: number
  end: number
}

export interface OccupiedInterval {
  start: bigint
  end: bigint
}

export function isSafeId(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value > 0
}

export function isChargerList(value: unknown): value is ChargerResponse[] {
  return Array.isArray(value) && value.every((charger: unknown) =>
    typeof charger === 'object' && charger !== null && 'id' in charger && isSafeId(charger.id)
    && 'name' in charger && typeof charger.name === 'string' && charger.name.trim().length > 0
  ) && new Set(value.map((charger) => charger.id)).size === value.length
}

export function readOccupiedIntervals(value: unknown): OccupiedInterval[] | undefined {
  if (!Array.isArray(value)) return undefined

  const intervals: OccupiedInterval[] = []
  for (const interval of value) {
    if (!interval || typeof interval.startAt !== 'string' || typeof interval.endAt !== 'string') return undefined
    const start = parsePreciseInstant(interval.startAt)
    const end = parsePreciseInstant(interval.endAt)
    if (start === undefined || end === undefined || start >= end) return undefined
    intervals.push({ start, end })
  }
  return intervals
}

export function getDaySlots(day: NonNullable<ReturnType<typeof getLondonDay>>): DaySlot[] {
  const slots: DaySlot[] = []
  for (let start = day.start; start < day.end; start += halfHour) {
    slots.push({ startAt: new Date(start).toISOString(), start, end: start + halfHour })
  }
  return slots
}

export function overlapsOccupied(intervals: OccupiedInterval[], start: number, end: number): boolean {
  const preciseStart = instantNanoseconds(start)
  const preciseEnd = instantNanoseconds(end)
  return intervals.some((interval) => interval.start < preciseEnd && interval.end > preciseStart)
}
