import { ApiResponseError } from '../../api/ApiError'
import { apiRequest } from '../../api/apiClient'
import type { CreateReservationRequest, ReservationResponse } from './types'

const reservationPath = '/api/reservations'
const protectionHeaders = { 'X-GreenCharge-Request': 'true' }

let identityInitialized = false
let pendingInitialization: Promise<ReservationResponse[]> | undefined

export function getMyReservations(signal?: AbortSignal): Promise<ReservationResponse[]> {
  if (identityInitialized) {
    return apiRequest<ReservationResponse[]>(reservationPath, { signal })
  }

  pendingInitialization ??= apiRequest<ReservationResponse[]>(reservationPath)
    .then((reservations) => {
      if (!Array.isArray(reservations)) {
        throw new ApiResponseError()
      }
      identityInitialized = true
      return reservations
    })
    .finally(() => {
      pendingInitialization = undefined
    })

  return pendingInitialization
}

export async function initializeReservationIdentity(): Promise<void> {
  if (!identityInitialized) {
    await getMyReservations()
  }
}

export async function createReservation(
  request: CreateReservationRequest,
  signal?: AbortSignal,
): Promise<ReservationResponse> {
  signal?.throwIfAborted()
  await initializeReservationIdentity()

  return apiRequest<ReservationResponse>(reservationPath, {
    method: 'POST',
    headers: protectionHeaders,
    json: request,
    signal,
  })
}

export async function cancelReservation(reservationId: number, signal?: AbortSignal): Promise<void> {
  signal?.throwIfAborted()
  await initializeReservationIdentity()

  return apiRequest(`${reservationPath}/${reservationId}`, {
    method: 'DELETE',
    headers: protectionHeaders,
    empty: true,
    signal,
  })
}
