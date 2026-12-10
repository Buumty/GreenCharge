import { describe, expect, it } from 'vitest'
import { isReservationList, isReservationResponse } from '../src/features/reservation/reservationValidation'

const reservation = {
  id: 21, chargerId: 17, startAt: '2026-10-25T01:30:00.000001+01:00',
  endAt: '2026-10-25T01:30:00.000001+00:00', durationHours: 1,
}

describe('reservation response validation', () => {
  it('accepts a positive safe identifier and an exact elapsed hour across DST', () => {
    expect(isReservationResponse(reservation)).toBe(true)
    expect(isReservationList([reservation])).toBe(true)
    expect(isReservationList([])).toBe(true)
  })

  it.each([
    ['a nonpositive ID', { id: 0 }],
    ['an unsafe charger ID', { chargerId: Number.MAX_SAFE_INTEGER + 1 }],
    ['a timestamp without an offset', { startAt: '2026-10-25T01:30:00' }],
    ['a duration outside the allowed range', { durationHours: 7 }],
    ['a fractional duration', { durationHours: 1.5 }],
    ['a length long by one microsecond', { endAt: '2026-10-25T01:30:00.000002+00:00' }],
    ['a length short by one microsecond', { endAt: '2026-10-25T01:30:00.000000+00:00' }],
  ])('rejects %s', (_description, fields) => {
    expect(isReservationResponse({ ...reservation, ...fields })).toBe(false)
  })

  it('rejects a list containing a duplicate identifier', () => {
    expect(isReservationList([reservation, { ...reservation, chargerId: 32 }])).toBe(false)
  })

  it.each([
    ['null', null],
    ['an object', {}],
    ['a list containing an invalid entry', [reservation, { ...reservation, id: -1 }]],
  ])('rejects %s', (_description, value) => {
    expect(isReservationList(value)).toBe(false)
  })
})
