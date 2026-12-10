import { formatPercentage, isChartPercentage } from '../forecastPresentation'

interface CleanEnergyGaugeProps {
  percentage: number | null
}

export function CleanEnergyGauge({ percentage }: CleanEnergyGaugeProps) {
  const canDraw = percentage === null || isChartPercentage(percentage)

  return (
    <div className="clean-energy">
      <h4>Clean energy share</h4>
      <div className="clean-energy-gauge">
        {canDraw && (
          <svg viewBox="0 0 112 112" aria-hidden="true" focusable="false">
            <circle className="gauge-track" cx="56" cy="56" r="48" />
            {percentage !== null && percentage > 0 && (
              <circle
                className="gauge-arc"
                cx="56"
                cy="56"
                r="48"
                pathLength="100"
                strokeDasharray="100"
                strokeDashoffset={100 - percentage}
                transform="rotate(-90 56 56)"
              />
            )}
          </svg>
        )}
        <span className={percentage === null ? 'gauge-no-data' : 'gauge-value'}>
          {percentage === null ? 'No data' : formatPercentage(percentage)}
        </span>
      </div>
      {!canDraw && <p className="forecast-warning">Inconsistent data: outside the 0–100% range.</p>}
    </div>
  )
}
