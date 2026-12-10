import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { deferredResponse } from './deferredResponse'

const request = { chargerId: 17, startAt: '2026-03-28T12:30:00Z', durationHours: 2 }
const reservation = { id: 21, ...request, endAt: '2026-03-28T14:30:00Z' }
const fetchMock = vi.fn<typeof fetch>()

beforeEach(() => {
  vi.resetModules()
  fetchMock.mockReset()
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => vi.unstubAllGlobals())

describe('reservation HTTP calls', () => {
  it('shares the first identity GET, then reads fresh reservations', async () => {
    const pending = deferredResponse()
    fetchMock.mockReturnValueOnce(pending.promise).mockResolvedValueOnce(Response.json([reservation]))
    const { getMyReservations, initializeReservationIdentity } = await import('../src/features/reservation/reservationApi')

    const identity = initializeReservationIdentity()
    const first = getMyReservations()
    const second = getMyReservations()
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(fetchMock).toHaveBeenCalledWith('/api/reservations', expect.objectContaining({
      method: 'GET', credentials: 'same-origin',
    }))
    pending.resolve(Response.json([]))
    await expect(Promise.all([identity, first, second])).resolves.toEqual([undefined, [], []])

    await expect(getMyReservations()).resolves.toEqual([reservation])
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('waits for identity before writing, sends the protection header, and accepts an empty 204', async () => {
    const pending = deferredResponse()
    fetchMock.mockReturnValueOnce(pending.promise)
      .mockResolvedValueOnce(Response.json(reservation, { status: 201 }))
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
    const { createReservation, cancelReservation } = await import('../src/features/reservation/reservationApi')

    const creation = createReservation(request)
    expect(fetchMock).toHaveBeenCalledTimes(1)
    pending.resolve(Response.json([]))
    await expect(creation).resolves.toEqual(reservation)
    await expect(cancelReservation(reservation.id)).resolves.toBeUndefined()

    const [, [postUrl, post], [deleteUrl, deletion]] = fetchMock.mock.calls
    expect(postUrl).toBe('/api/reservations')
    expect(post).toMatchObject({ method: 'POST', credentials: 'same-origin', body: JSON.stringify(request) })
    expect(new Headers(post?.headers).get('X-GreenCharge-Request')).toBe('true')
    expect(new Headers(post?.headers).get('Content-Type')).toBe('application/json')
    expect(deleteUrl).toBe('/api/reservations/21')
    expect(deletion).toMatchObject({ method: 'DELETE', credentials: 'same-origin' })
    expect(deletion?.body).toBeUndefined()
    expect(new Headers(deletion?.headers).get('X-GreenCharge-Request')).toBe('true')
  })

  it.each([
    [400, 'Invalid start time.'],
    [403, 'Request protection is required.'],
    [404, 'Reservation not found.'],
    [409, 'The selected slot is no longer available.'],
  ])('maps HTTP %s ProblemDetail to a readable error', async (status, detail) => {
    fetchMock.mockResolvedValueOnce(Response.json({ status, detail }, {
      status, headers: { 'Content-Type': 'application/problem+json' },
    }))
    const { apiRequest } = await import('../src/api/apiClient')

    await expect(apiRequest('/api/reservations')).rejects.toMatchObject({ name: 'ApiError', status, message: detail })
  })

  it('maps proxy HTML to a safe HTTP error', async () => {
    fetchMock.mockResolvedValueOnce(new Response('<html>Internal fault</html>', {
      status: 502, headers: { 'Content-Type': 'text/html' },
    }))
    const { apiRequest } = await import('../src/api/apiClient')

    await expect(apiRequest('/api/reservations')).rejects.toMatchObject({
      name: 'ApiError', status: 502, message: 'The service is temporarily unavailable.',
    })
  })

  it('does not retry POST after a proxy failure or DELETE after a network failure', async () => {
    fetchMock.mockResolvedValueOnce(Response.json([]))
      .mockResolvedValueOnce(new Response(null, { status: 502 }))
      .mockRejectedValueOnce(new TypeError('Connection dropped'))
    const { createReservation, cancelReservation } = await import('../src/features/reservation/reservationApi')

    await expect(createReservation(request)).rejects.toMatchObject({ name: 'ApiError', status: 502 })
    await expect(cancelReservation(reservation.id)).rejects.toMatchObject({ name: 'ApiNetworkError' })
    expect(fetchMock.mock.calls.map(([, options]) => options?.method)).toEqual(['GET', 'POST', 'DELETE'])
  })
})
