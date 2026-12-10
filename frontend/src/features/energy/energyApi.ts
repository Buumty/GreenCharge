import { apiRequest } from '../../api/apiClient'
import type { ChargingWindow, DailyEnergyMix } from './types'

export function getEnergyMix(signal?: AbortSignal): Promise<DailyEnergyMix[]> {
  return apiRequest<DailyEnergyMix[]>('/api/energy-mix', { signal })
}

export function getChargingWindow(hours: number, signal?: AbortSignal): Promise<ChargingWindow> {
  const query = new URLSearchParams({ hours: String(hours) })
  return apiRequest<ChargingWindow>(`/api/charging-window?${query}`, { signal })
}
