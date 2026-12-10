import { formatForecastDate } from '../forecastPresentation'
import type { DailyEnergyMix } from '../types'
import { CleanEnergyGauge } from './CleanEnergyGauge'
import { EnergySourceBreakdown } from './EnergySourceBreakdown'

interface EnergyDayCardProps {
  day: DailyEnergyMix
  label: string
}

const coverageLabels = {
  complete: 'Complete forecast',
  partial: 'Partial forecast',
  missing: 'No data available',
}

export function EnergyDayCard({ day, label }: EnergyDayCardProps) {
  const { date, availableIntervals, expectedIntervals, cleanEnergyPercentage, generationMix } = day
  const coverage = availableIntervals === 0 ? 'missing' : availableIntervals === expectedIntervals ? 'complete' : 'partial'

  return (
    <article className="forecast-card surface">
      <header className="forecast-card-header">
        <h3>{label}</h3>
        <time dateTime={date}>{formatForecastDate(date)}</time>
      </header>
      <div className="forecast-coverage">
        <span className={`forecast-coverage-label forecast-coverage-${coverage}`}>
          {coverageLabels[coverage]}
        </span>
        <span>{availableIntervals}/{expectedIntervals} intervals</span>
        {coverage === 'partial' && <p>Values are based on the available intervals.</p>}
      </div>
      <CleanEnergyGauge percentage={cleanEnergyPercentage} />
      <EnergySourceBreakdown generationMix={generationMix} />
    </article>
  )
}
