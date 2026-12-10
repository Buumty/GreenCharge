import { formatPercentage, isChartPercentage } from '../forecastPresentation'
import type { DailyEnergyMix } from '../types'

interface EnergySourceBreakdownProps {
  generationMix: DailyEnergyMix['generationMix']
}

export function EnergySourceBreakdown({ generationMix }: EnergySourceBreakdownProps) {
  const sources = Object.entries(generationMix).sort(([first, firstShare], [second, secondShare]) => {
    if (firstShare !== secondShare) return secondShare - firstShare
    if (first === second) return 0
    return first < second ? -1 : 1
  })

  return (
    <div className="energy-sources">
      <h4>Energy sources</h4>
      {sources.length === 0 ? (
        <p>No source data available.</p>
      ) : (
        <ul className="energy-source-list">
          {sources.map(([source, percentage]) => (
            <li key={source}>
              <div className="energy-source-row">
                <span className="energy-source-name">{source.charAt(0).toUpperCase() + source.slice(1)}</span>
                <span className="energy-source-value">{formatPercentage(percentage)}</span>
              </div>
              {isChartPercentage(percentage) ? (
                <span className="energy-source-track" aria-hidden="true">
                  <span style={{ inlineSize: `${percentage}%` }} />
                </span>
              ) : (
                <p className="forecast-warning">Outside the 0–100% range.</p>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
