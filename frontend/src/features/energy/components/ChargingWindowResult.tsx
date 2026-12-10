import { formatChargingDuration, formatChargingTime } from '../chargingWindowPresentation'
import { formatPercentage, isChartPercentage } from '../forecastPresentation'
import type { ChargingWindow } from '../types'

interface ChargingWindowResultProps {
  window: ChargingWindow
  onReserve: (startAt: string, durationHours: number) => void
  reserveDisabled: boolean
}

export function ChargingWindowResult({ window, onReserve, reserveDisabled }: ChargingWindowResultProps) {
  const { from, to, durationHours, cleanEnergyPercentage } = window

  return (
    <div className="window-result">
      <h3>Recommended charging window</h3>
      <dl className="window-details">
        <div>
          <dt>Start</dt>
          <dd><time dateTime={from}>{formatChargingTime(from)}</time></dd>
        </div>
        <div>
          <dt>End</dt>
          <dd><time dateTime={to}>{formatChargingTime(to)}</time></dd>
        </div>
        <div>
          <dt>Duration</dt>
          <dd>{formatChargingDuration(durationHours)}</dd>
        </div>
        <div>
          <dt>Average clean energy share</dt>
          <dd className="window-share">{formatPercentage(cleanEnergyPercentage)}</dd>
        </div>
      </dl>
      {!isChartPercentage(cleanEnergyPercentage) && (
        <p className="forecast-warning">Inconsistent data: outside the 0–100% range.</p>
      )}
      <p className="window-time-zone">Times shown in Europe/London.</p>
      <button
        className="booking-action"
        type="button"
        disabled={reserveDisabled}
        onClick={() => onReserve(from, durationHours)}
      >
        Reserve this time
      </button>
    </div>
  )
}
