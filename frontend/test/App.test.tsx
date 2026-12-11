// @vitest-environment jsdom

import '@testing-library/jest-dom/vitest'
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { StrictMode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { DailyEnergyMix } from '../src/features/energy/types'
import type { CreateReservationRequest, ReservationResponse } from '../src/features/reservation/types'
import { deferredResponse } from './deferredResponse'

const now = Date.parse('2026-03-28T10:00:00Z')
const startAt = '2026-03-28T12:30:00.000Z'
const storedReservation: ReservationResponse = {
  id: 21, chargerId: 17, startAt, endAt: '2026-03-28T14:30:00.000Z', durationHours: 2,
}

const forecast: DailyEnergyMix[] = [
  { date: '2026-03-28', generationMix: { wind: 47, solar: 13 }, cleanEnergyPercentage: 60, availableIntervals: 48, expectedIntervals: 48 },
  { date: '2026-03-29', generationMix: {}, cleanEnergyPercentage: null, availableIntervals: 0, expectedIntervals: 46 },
]

function problem(status: number, detail: string) {
  return Response.json({ status, detail }, { status, headers: { 'Content-Type': 'application/problem+json' } })
}

function mockBackend(initialReservations: ReservationResponse[] = []) {
  const reservations = [...initialReservations]
  const requests: { method: string; path: string; body?: CreateReservationRequest }[] = []
  const backend = {
    reservations,
    requests,
    chargers: (): Response | Promise<Response> => Response.json([{ id: 17, name: 'Riverside North' }]),
    forecast: () => Response.json(forecast),
    create: (request: CreateReservationRequest): Response | Promise<Response> => {
      const { startAt, durationHours } = request
      const endAt = new Date(Date.parse(startAt) + durationHours * 3_600_000).toISOString()
      const reservation = { id: 101, ...request, endAt }
      reservations.push(reservation)
      return Response.json(reservation, { status: 201 })
    },
    cancel: (id: number): Response | Promise<Response> => {
      const index = reservations.findIndex((reservation) => reservation.id === id)
      if (index < 0) return problem(404, 'Reservation not found.')
      reservations.splice(index, 1)
      return new Response(null, { status: 204 })
    },
  }

  vi.stubGlobal('fetch', vi.fn<typeof fetch>(async (input, options) => {
    const url = new URL(String(input), 'http://localhost')
    const method = options?.method ?? 'GET'
    const { pathname: path, searchParams } = url
    const body = typeof options?.body === 'string' ? JSON.parse(options.body) as CreateReservationRequest : undefined
    requests.push({ path: path + url.search, method, body })

    if (method === 'GET') {
      if (path === '/api/energy-mix') return backend.forecast()
      if (path === '/api/charging-window') {
        const durationHours = Number(searchParams.get('hours'))
        const to = new Date(Date.parse(startAt) + durationHours * 3_600_000).toISOString()
        return Response.json({ from: startAt, to, durationHours, cleanEnergyPercentage: 65 })
      }
      if (path === '/api/chargers') return backend.chargers()
      if (path === '/api/chargers/17/reservations') {
        return Response.json(reservations.map(({ startAt, endAt }) => ({ startAt, endAt })))
      }
      if (path === '/api/reservations') return Response.json(reservations)
    }

    if (method === 'POST' && path === '/api/reservations' && body) return backend.create(body)
    if (method === 'DELETE' && /^\/api\/reservations\/\d+$/.test(path)) {
      return backend.cancel(Number(path.split('/').at(-1)))
    }
    throw new Error(`Unexpected test request: ${method} ${url.pathname}`)
  }))

  return backend
}

async function openDashboard() {
  const { default: App } = await import('../src/App')
  const user = userEvent.setup()
  render(<StrictMode><App /></StrictMode>)
  await screen.findByRole('region', { name: 'Charger availability' })
  return user
}

function section(name: string) {
  return within(screen.getByRole('region', { name }))
}

const calendar = () => section('Charger availability')
const myReservations = () => section('My reservations')
const submit = () => calendar().getByRole('button', { name: 'Confirm reservation' })
const slotName = (time: string, state: string) => new RegExp(`^${time} GMT\\+0\\s*${state}$`)
const slot = (time: string, state: string) => calendar().findByRole('button', { name: slotName(time, state) })
const cancellation = () => myReservations().getByRole('button', { name: 'Confirm cancellation' })

async function prepareBooking(user: ReturnType<typeof userEvent.setup>, time = '12:30') {
  await user.click(await slot(time, 'Available'))
  await waitFor(() => expect(submit()).toBeEnabled())
}

beforeEach(() => {
  vi.resetModules()
  vi.spyOn(Date, 'now').mockReturnValue(now)
})

afterEach(() => {
  cleanup()
  vi.useRealTimers()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('backend startup', () => {
  it('waits for valid charger data and opens the dashboard automatically in StrictMode', async () => {
    const { default: App } = await import('../src/App')
    vi.useFakeTimers()
    const backend = mockBackend()
    const ready = backend.chargers
    backend.chargers = vi.fn(ready)
      .mockReturnValueOnce(problem(504, 'The upstream response timed out.'))
      .mockReturnValueOnce(new Response('<html>Starting service</html>', { headers: { 'Content-Type': 'text/html' } }))
      .mockReturnValueOnce(Response.json({ status: 'starting' }))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))

    render(<StrictMode><App /></StrictMode>)
    expect(screen.getByRole('status')).toHaveTextContent('We’ll retry automatically')

    await act(() => vi.advanceTimersByTimeAsync(39_999))
    expect(backend.requests.map(({ method, path }) => [method, path]))
      .toEqual(Array.from({ length: 4 }, () => ['GET', '/api/chargers']))
    expect(screen.queryByRole('region', { name: 'UK energy forecast' })).not.toBeInTheDocument()
    expect(fetch).toHaveBeenNthCalledWith(1, '/api/chargers', expect.objectContaining({
      method: 'GET', credentials: 'same-origin', signal: expect.any(AbortSignal),
    }))

    await act(() => vi.advanceTimersByTimeAsync(1))
    expect(screen.getByRole('option', { name: 'Riverside North' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'UK energy forecast' })).toBeInTheDocument()
    await act(() => vi.advanceTimersByTimeAsync(100_000))
    expect(backend.chargers).toHaveBeenCalledTimes(5)
    expect(backend.requests.filter(({ path }) => path === '/api/reservations')).toEqual([
      { method: 'GET', path: '/api/reservations' },
    ])
    expect(backend.requests.every(({ method }) => method === 'GET')).toBe(true)
  })

  it('aborts stalled probes, stops after the limit and starts a fresh cycle on manual retry', async () => {
    const { default: App } = await import('../src/App')
    vi.useFakeTimers()
    const backend = mockBackend()
    const ready = backend.chargers
    const stalled = deferredResponse()
    backend.chargers = () => stalled.promise
    render(<StrictMode><App /></StrictMode>)

    await act(() => vi.advanceTimersByTimeAsync(100_000))
    expect(backend.requests).toHaveLength(10)
    expect(vi.mocked(fetch).mock.calls.every(([, options]) => options?.signal?.aborted)).toBe(true)
    expect(screen.getByRole('alert')).toHaveTextContent('taking too long')
    await act(async () => stalled.resolve(Response.json([{ id: 99, name: 'Stale charger' }])))
    await act(() => vi.advanceTimersByTimeAsync(100_000))
    expect(backend.requests).toHaveLength(10)
    expect(screen.queryByRole('region', { name: 'Charger availability' })).not.toBeInTheDocument()

    backend.chargers = ready
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(screen.getByRole('status')).toHaveTextContent('The server may be waking up')
    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(screen.getByRole('option', { name: 'Riverside North' })).toBeInTheDocument()
  })

  it('aborts the active probe and clears the retry timer on unmount', async () => {
    const { default: App } = await import('../src/App')
    vi.useFakeTimers()
    const backend = mockBackend()
    backend.chargers = () => deferredResponse().promise
    const { unmount } = render(<StrictMode><App /></StrictMode>)

    await act(() => vi.advanceTimersByTimeAsync(0))
    const signal = vi.mocked(fetch).mock.calls[0][1]?.signal
    expect(signal?.aborted).toBe(false)
    unmount()
    expect(signal?.aborted).toBe(true)
    await act(() => vi.advanceTimersByTimeAsync(100_000))
    expect(backend.requests).toHaveLength(1)
  })
})

describe('energy forecast and recommendation', () => {
  it('displays the forecast and distinguishes a day without data', async () => {
    mockBackend()
    await openDashboard()
    const energy = section('UK energy forecast')

    expect(await energy.findByText('60%')).toBeInTheDocument()
    expect(energy.getByText('Wind')).toBeInTheDocument()
    expect(energy.getByText('Complete forecast')).toBeInTheDocument()
    expect(energy.getByText('No data available')).toBeInTheDocument()
    expect(energy.getByText('0/46 intervals')).toBeInTheDocument()
  })

  it('shows an API error and lets the user retry to an empty forecast', async () => {
    const backend = mockBackend()
    backend.forecast = () => problem(502, 'Energy forecast unavailable.')
    const user = await openDashboard()
    const energy = section('UK energy forecast')

    expect(await energy.findByRole('alert')).toHaveTextContent('Energy forecast unavailable.')
    backend.forecast = () => Response.json([])
    await user.click(energy.getByRole('button', { name: 'Retry' }))
    expect(await energy.findByText('No forecast days are available.')).toBeInTheDocument()
  })

  it('uses the newly selected duration and hands off the recommended slot without creating a reservation', async () => {
    const backend = mockBackend()
    const user = await openDashboard()
    const window = section('Optimal charging window')

    expect(window.getByRole('radio', { name: '2 hours' })).toBeChecked()
    await user.click(window.getByRole('radio', { name: '3 hours' }))
    expect(await window.findByText(/15:30/)).toBeInTheDocument()
    expect(backend.requests.some(({ path }) => path === '/api/charging-window?hours=3')).toBe(true)
    await user.click(window.getByRole('button', { name: 'Reserve this time' }))

    expect(await slot('12:30', 'Selected start')).toHaveAttribute('aria-pressed', 'true')
    expect(calendar().getByRole('combobox', { name: 'Duration' })).toHaveValue('3')
    const details = within(calendar().getByRole('group', { name: 'Reservation details' }))
    expect(details.getByText(/15:30/)).toBeInTheDocument()
    expect(backend.requests.some(({ method }) => method === 'POST')).toBe(false)
  })
})

describe('creating and cancelling reservations', () => {
  it('confirms one POST for repeated clicks and updates both views', async () => {
    const backend = mockBackend()
    const user = await openDashboard()
    await prepareBooking(user)
    expect(await myReservations().findByText('No reservations yet.')).toBeInTheDocument()

    const confirm = submit()
    act(() => {
      confirm.click()
      confirm.click()
    })

    expect(await calendar().findByRole('heading', { name: 'Reservation confirmed' })).toBeInTheDocument()
    expect(await myReservations().findByText('Reservation #101')).toBeInTheDocument()
    expect(await slot('12:30', 'Reserved')).toBeDisabled()
    expect(backend.requests.filter(({ method }) => method === 'POST')).toEqual([
      { method: 'POST', path: '/api/reservations', body: { chargerId: 17, startAt, durationHours: 2 } },
    ])
  })

  it('shows a 409 conflict and refreshes the occupied slot', async () => {
    const backend = mockBackend()
    backend.create = () => {
      backend.reservations.push(storedReservation)
      return problem(409, 'This time is already reserved.')
    }
    const user = await openDashboard()
    await prepareBooking(user)
    await user.click(submit())

    expect(await calendar().findByRole('alert')).toHaveTextContent('This time is already reserved.')
    expect(await slot('12:30', 'Reserved')).toBeDisabled()
    expect(submit()).toBeDisabled()
    expect(backend.requests.filter(({ method }) => method === 'POST')).toHaveLength(1)
  })

  it('reconciles an unconfirmed POST once and shows the matching reservation', async () => {
    const backend = mockBackend()
    backend.create = () => {
      backend.reservations.push(storedReservation)
      return problem(502, 'The upstream response failed.')
    }
    const user = await openDashboard()
    await prepareBooking(user)
    await user.click(submit())

    expect(await calendar().findByRole('heading', { name: 'Matching reservation found' })).toBeInTheDocument()
    expect(await myReservations().findByText('Reservation #21')).toBeInTheDocument()
    expect(await slot('12:30', 'Reserved')).toBeDisabled()
    expect(backend.requests.filter(({ method, path }) => method === 'GET' && path === '/api/reservations')).toHaveLength(2)
    expect(backend.requests.filter(({ method }) => method === 'POST')).toHaveLength(1)
  })

  it('offers Keep reservation, then cancels on explicit confirmation and frees the time', async () => {
    const backend = mockBackend([storedReservation])
    const user = await openDashboard()
    const list = myReservations()

    expect(await list.findByRole('heading', { name: 'Riverside North' })).toBeInTheDocument()
    expect(list.getByText('Upcoming')).toBeInTheDocument()
    expect(await slot('12:30', 'Reserved')).toBeDisabled()
    await user.click(list.getByRole('button', { name: 'Cancel reservation #21' }))
    expect(list.getByText('Are you sure you want to cancel this reservation?')).toBeInTheDocument()
    expect(backend.requests.some(({ method }) => method === 'DELETE')).toBe(false)
    await user.click(list.getByRole('button', { name: 'Keep reservation' }))
    expect(list.getByText('Reservation #21')).toBeInTheDocument()
    expect(backend.requests.some(({ method }) => method === 'DELETE')).toBe(false)

    await user.click(list.getByRole('button', { name: 'Cancel reservation #21' }))
    await user.click(cancellation())
    expect(await list.findByText('Reservation #21 cancelled.')).toBeInTheDocument()
    expect(await list.findByText('No reservations yet.')).toBeInTheDocument()
    expect(await slot('12:30', 'Available')).toBeEnabled()
    expect(backend.requests.filter(({ method }) => method === 'DELETE').map(({ path }) => path)).toEqual(['/api/reservations/21'])
  })

  it('reports an unconfirmed DELETE and the absence of the record after refreshing', async () => {
    const backend = mockBackend([storedReservation])
    backend.cancel = () => {
      backend.reservations.length = 0
      return problem(504, 'The upstream response timed out.')
    }
    const user = await openDashboard()
    const list = myReservations()
    await user.click(await list.findByRole('button', { name: 'Cancel reservation #21' }))
    await user.click(cancellation())

    expect(await list.findByText(/It is no longer visible in My reservations/))
      .toHaveTextContent('We could not confirm whether your reservation was cancelled.')
    expect(list.queryByText('Reservation #21 cancelled.')).not.toBeInTheDocument()
    expect(await slot('12:30', 'Available')).toBeEnabled()
    expect(backend.requests.filter(({ method, path }) => method === 'GET' && path === '/api/reservations')).toHaveLength(2)
    expect(backend.requests.filter(({ method }) => method === 'DELETE')).toHaveLength(1)
  })

  it.each(['POST', 'DELETE'] as const)('blocks the competing operation while %s is pending', async (first) => {
    const backend = mockBackend([storedReservation])
    const pending = deferredResponse()
    backend.create = () => pending.promise
    backend.cancel = () => pending.promise
    const user = await openDashboard()
    await prepareBooking(user, '15:30')
    const list = myReservations()
    await user.click(await list.findByRole('button', { name: 'Cancel reservation #21' }))

    const post = submit()
    const deletion = cancellation()
    const [winner, blocked] = first === 'POST' ? [post, deletion] : [deletion, post]
    act(() => {
      winner.click()
      blocked.click()
    })
    await waitFor(() => expect(backend.requests.filter(({ method }) => method !== 'GET').map(({ method }) => method))
      .toEqual([first]))
    expect(blocked).toBeDisabled()

    await act(async () => pending.resolve(problem(403, 'Request protection is required.')))
    expect(await screen.findByRole('alert')).toHaveTextContent('Request protection is required.')
    expect(backend.requests.filter(({ method }) => method !== 'GET')).toHaveLength(1)
  })
})
