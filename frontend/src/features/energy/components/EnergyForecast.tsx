import { useEffect, useState } from 'react'
import { ApiError, ApiNetworkError, ApiResponseError } from '../../../api/ApiError'
import { getEnergyMix } from '../energyApi'
import { isCalendarDate } from '../forecastPresentation'
import type { DailyEnergyMix } from '../types'
import { EnergyDayCard } from './EnergyDayCard'
import '../energy.css'

const forecastDays = ['Today', 'Tomorrow', 'Day after tomorrow']

type ForecastState =
  | { status: 'loading' }
  | { status: 'ready'; days: DailyEnergyMix[] }
  | { status: 'empty' }
  | { status: 'error'; message: string }

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

function isForecastDay(value: unknown): value is DailyEnergyMix {
  if (!isRecord(value)) return false

  const { date, generationMix, cleanEnergyPercentage, availableIntervals, expectedIntervals } = value
  return typeof date === 'string' && isCalendarDate(date)
    && isRecord(generationMix)
    && Object.entries(generationMix).every(([source, percentage]) => source.trim() && isFiniteNumber(percentage))
    && (cleanEnergyPercentage === null || isFiniteNumber(cleanEnergyPercentage))
    && typeof availableIntervals === 'number' && Number.isSafeInteger(availableIntervals) && availableIntervals >= 0
    && typeof expectedIntervals === 'number' && Number.isSafeInteger(expectedIntervals) && expectedIntervals > 0
    && availableIntervals <= expectedIntervals
}

function isForecast(value: unknown): value is DailyEnergyMix[] {
  return Array.isArray(value) && value.length <= forecastDays.length && value.every(isForecastDay)
    && new Set(value.map((day) => day.date)).size === value.length
}

export function EnergyForecast() {
  const [attempt, setAttempt] = useState(0)
  const [state, setState] = useState<ForecastState>({ status: 'loading' })

  useEffect(() => {
    const controller = new AbortController()

    void getEnergyMix(controller.signal).then((days) => {
      if (controller.signal.aborted) return
      if (!isForecast(days)) throw new ApiResponseError()
      setState(days.length ? { status: 'ready', days } : { status: 'empty' })
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return
      const message = error instanceof ApiError || error instanceof ApiNetworkError || error instanceof ApiResponseError
        ? error.message
        : 'Could not load the energy forecast.'
      setState({ status: 'error', message })
    })

    return () => controller.abort()
  }, [attempt])

  function retry() {
    setState({ status: 'loading' })
    setAttempt((previous) => previous + 1)
  }

  return (
    <section className="forecast" aria-labelledby="forecast-title">
      <h2 id="forecast-title">UK energy forecast</h2>
      {state.status === 'ready' && (
        <div className="forecast-grid">
          {state.days.map((day, index) => (
            <EnergyDayCard key={day.date} day={day} label={forecastDays[index]} />
          ))}
        </div>
      )}
      {state.status === 'loading' && (
        <p className="panel-placeholder" role="status">Loading the energy forecast…</p>
      )}
      {state.status === 'empty' && (
        <p className="panel-placeholder" role="status">No forecast days are available.</p>
      )}
      {state.status === 'error' && (
        <div className="panel-placeholder forecast-error">
          <p role="alert">{state.message}</p>
          <button className="forecast-retry" type="button" onClick={retry}>Retry</button>
        </div>
      )}
    </section>
  )
}
