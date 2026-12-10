import { describe, expect, it } from 'vitest'
import { getDaySlots, overlapsOccupied, readOccupiedIntervals } from '../src/features/charger/availability'
import { draftFromRecommendation } from '../src/features/reservation/reservationDraft'
import { addHours, formatLondonClock, getLondonDate, getLondonDay, parsePreciseInstant } from '../src/utils/dateTime'

describe('Europe/London calendar', () => {
  it.each([
    ['2026-03-28', 48, '2026-03-28T00:00:00.000Z', '2026-03-29T00:00:00.000Z'],
    ['2026-03-29', 46, '2026-03-29T00:00:00.000Z', '2026-03-29T23:00:00.000Z'],
    ['2026-10-25', 50, '2026-10-24T23:00:00.000Z', '2026-10-26T00:00:00.000Z'],
  ])('builds the %s day from real half-hour intervals', (date, count, start, end) => {
    const slots = getDaySlots(getLondonDay(date)!)

    expect(slots).toHaveLength(count)
    expect(slots[0].startAt).toBe(start)
    expect(new Date(slots.at(-1)!.end).toISOString()).toBe(end)
  })

  it('distinguishes the repeated autumn clock times', () => {
    const slots = getDaySlots(getLondonDay('2026-10-25')!)
    const repeated = slots.filter(({ start }) => formatLondonClock(start).startsWith('01:30'))

    expect(repeated.map(({ start, startAt }) => [startAt, formatLondonClock(start)])).toEqual([
      ['2026-10-25T00:30:00.000Z', '01:30 GMT+1'],
      ['2026-10-25T01:30:00.000Z', '01:30 GMT+0'],
    ])
  })

  it('keeps elapsed time and the next London date when a period crosses midnight', () => {
    const start = Date.parse('2026-03-28T23:30:00Z')
    const end = addHours(start, 3)

    expect(getLondonDate(end)).toBe('2026-03-29')
    expect(formatLondonClock(end)).toBe('03:30 GMT+1')
    expect(overlapsOccupied(readOccupiedIntervals([
      { startAt: '2026-03-29T02:00:00Z', endAt: '2026-03-29T03:00:00Z' },
    ])!, start, end)).toBe(true)
  })

  it('carries the exact recommended instant and duration into the London date', () => {
    const recommendation = '2026-03-29T23:30:00.000000Z'
    const draft = draftFromRecommendation(
      { date: '2026-03-29', startAt: null, durationHours: 2 },
      recommendation, 3, Date.parse('2026-03-29T12:00:00Z'),
    )

    expect(draft).toEqual({
      date: '2026-03-30', startAt: recommendation, durationHours: 3, recommendation: 'selected',
    })
    expect(parsePreciseInstant(draft.startAt!)).toBe(parsePreciseInstant('2026-03-30T00:30:00+01:00'))
  })
})

describe('half-open charger availability', () => {
  const start = Date.parse('2026-03-28T12:00:00Z')
  const end = Date.parse('2026-03-28T14:00:00Z')

  it.each([
    ['touches at the start', '11:00:00', '12:00:00', false],
    ['touches at the end', '14:00:00', '15:00:00', false],
    ['overlaps', '13:00:00', '15:00:00', true],
    ['overlaps outside the half-hour grid', '12:15:00', '13:15:00', true],
    ['overlaps by one microsecond at the start', '11:00:00', '12:00:00.000001', true],
    ['overlaps by one microsecond at the end', '13:59:59.999999', '15:00:00', true],
  ])('%s', (_description, occupiedStart, occupiedEnd, conflicts) => {
    const occupied = readOccupiedIntervals([{
      startAt: `2026-03-28T${occupiedStart}Z`, endAt: `2026-03-28T${occupiedEnd}Z`,
    }])!

    expect(overlapsOccupied(occupied, start, end)).toBe(conflicts)
  })
})
