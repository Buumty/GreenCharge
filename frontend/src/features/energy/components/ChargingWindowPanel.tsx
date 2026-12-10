import { useEffect, useId, useState } from 'react'
import { ApiError, ApiNetworkError, ApiResponseError } from '../../../api/ApiError'
import { formatChargingDuration, isChargingWindow } from '../chargingWindowPresentation'
import { getChargingWindow } from '../energyApi'
import type { ChargingWindow } from '../types'
import { ChargingWindowResult } from './ChargingWindowResult'
import '../energy.css'

const durations = [1, 2, 3, 4, 5, 6]

interface WindowRequest {
  hours: number
}

type ChargingWindowState =
  | { status: 'loading' }
  | { status: 'ready'; window: ChargingWindow }
  | { status: 'empty' }
  | { status: 'error'; message: string }

interface WindowResponse {
  request: WindowRequest
  state: ChargingWindowState
}

interface ChargingWindowPanelProps {
  onReserve: (startAt: string, durationHours: number) => void
  reserveDisabled: boolean
}

export function ChargingWindowPanel({ onReserve, reserveDisabled }: ChargingWindowPanelProps) {
  const durationGroup = useId()
  const [request, setRequest] = useState<WindowRequest>({ hours: 2 })
  const [response, setResponse] = useState<WindowResponse>()
  const state: ChargingWindowState = response?.request === request ? response.state : { status: 'loading' }

  useEffect(() => {
    const controller = new AbortController()

    void getChargingWindow(request.hours, controller.signal).then((window) => {
      if (controller.signal.aborted) return
      if (!isChargingWindow(window, request.hours)) throw new ApiResponseError()
      setResponse({ request, state: { status: 'ready', window } })
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return
      if (error instanceof ApiError && error.status === 404) {
        setResponse({ request, state: { status: 'empty' } })
        return
      }

      const message = error instanceof ApiError || error instanceof ApiNetworkError || error instanceof ApiResponseError
        ? error.message
        : 'Could not load a charging recommendation.'
      setResponse({ request, state: { status: 'error', message } })
    })

    return () => controller.abort()
  }, [request])

  function chooseDuration(hours: number) {
    setRequest((previous) => previous.hours === hours ? previous : { hours })
  }

  return (
    <section className="surface panel" aria-labelledby="charging-window-title">
      <h2 id="charging-window-title">Optimal charging window</h2>
      <fieldset className="window-duration">
        <legend>Charging duration</legend>
        <div className="window-duration-options">
          {durations.map((hours) => (
            <label key={hours} className="window-duration-option">
              <input
                className="visually-hidden"
                type="radio"
                name={durationGroup}
                value={hours}
                aria-label={formatChargingDuration(hours)}
                checked={request.hours === hours}
                onChange={() => chooseDuration(hours)}
              />
              <span aria-hidden="true">{hours} h</span>
            </label>
          ))}
        </div>
      </fieldset>
      <div aria-live="polite">
        {state.status === 'ready' && (
          <ChargingWindowResult window={state.window} onReserve={onReserve} reserveDisabled={reserveDisabled} />
        )}
        {state.status === 'loading' && (
          <p className="panel-placeholder">Finding a charging window for {formatChargingDuration(request.hours)}…</p>
        )}
        {state.status === 'empty' && (
          <p className="panel-placeholder">No suitable charging window is available for the selected duration.</p>
        )}
      </div>
      {state.status === 'error' && (
        <div className="panel-placeholder window-error">
          <p role="alert">{state.message}</p>
          <button className="window-retry" type="button" onClick={() => setRequest({ hours: request.hours })}>
            Retry
          </button>
        </div>
      )}
    </section>
  )
}
