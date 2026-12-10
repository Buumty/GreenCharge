import { apiRequest } from '../../api/apiClient'
import type { OccupiedSlot } from '../reservation/types'
import type { ChargerResponse } from './types'

export function getChargers(signal?: AbortSignal): Promise<ChargerResponse[]> {
  return apiRequest<ChargerResponse[]>('/api/chargers', { signal })
}

export function getChargerAvailability(
  chargerId: number,
  rangeStart: string,
  rangeEnd: string,
  signal?: AbortSignal,
): Promise<OccupiedSlot[]> {
  const query = new URLSearchParams({ rangeStart, rangeEnd })
  return apiRequest<OccupiedSlot[]>(`/api/chargers/${chargerId}/reservations?${query}`, { signal })
}
