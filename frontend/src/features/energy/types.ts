export interface DailyEnergyMix {
  date: string
  generationMix: Record<string, number>
  cleanEnergyPercentage: number | null
  availableIntervals: number
  expectedIntervals: number
}

export interface ChargingWindow {
  from: string
  to: string
  durationHours: number
  cleanEnergyPercentage: number
}
