export interface CreateReservationRequest {
  chargerId: number
  startAt: string
  durationHours: number
}

export interface ReservationResponse {
  id: number
  chargerId: number
  startAt: string
  endAt: string
  durationHours: number
}

export interface OccupiedSlot {
  startAt: string
  endAt: string
}
