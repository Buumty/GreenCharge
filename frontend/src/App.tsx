import { useEffect, useRef, useState } from 'react'
import { SiteHeader } from './components/SiteHeader'
import { ChargerAvailability } from './features/charger/components/ChargerAvailability'
import type { ChargerResponse } from './features/charger/types'
import { useChargers } from './features/charger/useChargers'
import { ChargingWindowPanel } from './features/energy/components/ChargingWindowPanel'
import { EnergyForecast } from './features/energy/components/EnergyForecast'
import { MyReservations } from './features/reservation/components/MyReservations'
import { draftFromRecommendation } from './features/reservation/reservationDraft'
import type { ReservationDraft } from './features/reservation/reservationDraft'
import type { ReservationResponse } from './features/reservation/types'
import { useReservationIdentity } from './features/reservation/useReservationIdentity'
import { getLondonDate } from './utils/dateTime'
import './styles/layout.css'

function App() {
  const { list, retry } = useChargers()

  return (
    <>
      <a className="skip-link" href="#dashboard">Skip to dashboard</a>
      <SiteHeader />
      <main className="page-width dashboard" id="dashboard" tabIndex={-1}>
        {list.status === 'ready' ? <Dashboard chargers={list.chargers} /> : (
          <section className="surface panel" aria-labelledby="startup-title">
            <div className="section-heading">
              <h1 id="startup-title">Connecting to GreenCharge</h1>
              {list.status === 'loading' ? (
                <p role="status">The server may be waking up. We’ll retry automatically for up to about 100 seconds.</p>
              ) : (
                <p role="alert">GreenCharge is taking too long to respond. Try connecting again.</p>
              )}
            </div>
            {list.status === 'error' && (
              <button type="button" className="booking-action" onClick={retry}>Try again</button>
            )}
          </section>
        )}
      </main>
      <footer className="site-footer">
        <div className="page-width footer-content">
          <span className="footer-brand">GreenCharge</span>
          <span>Energy data source: UK Carbon Intensity API</span>
        </div>
      </footer>
    </>
  )
}

function Dashboard({ chargers }: { chargers: ChargerResponse[] }) {
  const identity = useReservationIdentity()
  const [draft, setDraft] = useState<ReservationDraft>(() => ({
    date: getLondonDate(Date.now()), startAt: null, durationHours: 2,
  }))
  const [now, setNow] = useState(Date.now)
  const mutationLock = useRef(false)
  const [mutation, setMutation] = useState<'create' | 'cancel'>()
  const [{ revision: reservationRevision, read: revisionRead }, setReservationRevision] = useState<{
    revision: number
    read?: Promise<ReservationResponse[]>
  }>({ revision: 0 })

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 30_000)
    return () => window.clearInterval(timer)
  }, [])

  function tryStartMutation(operation: 'create' | 'cancel') {
    if (mutationLock.current || identity.state.status !== 'ready') return false
    mutationLock.current = true
    setMutation(operation)
    return true
  }

  function finishMutation() {
    mutationLock.current = false
    setMutation(undefined)
  }

  function useRecommendedTime(startAt: string, durationHours: number) {
    if (mutationLock.current) return
    const now = Date.now()
    setDraft((current) => draftFromRecommendation(current, startAt, durationHours, now))
    document.getElementById('charger-availability')?.focus()
  }

  function reservationCreated() {
    setDraft((current) => ({ ...current, startAt: null, recommendation: undefined }))
  }

  function reservationsChanged(read?: Promise<ReservationResponse[]>) {
    setReservationRevision(({ revision }) => ({ revision: revision + 1, read }))
    setNow(Date.now())
  }

  return (
    <>
      <section className="intro" aria-labelledby="intro-title">
        <div>
          <h1 id="intro-title">Charge smarter. <span>Charge greener.</span></h1>
          <p>Plan your EV charging around cleaner energy.</p>
        </div>
        <dl className="time-zone">
          <dt>Charging time zone</dt>
          <dd>Europe/London</dd>
        </dl>
      </section>
      <EnergyForecast />
      <ChargingWindowPanel onReserve={useRecommendedTime} reserveDisabled={mutation !== undefined} />
      <ChargerAvailability
        draft={draft} identityReady={identity.state.status === 'ready'} now={now}
        submitting={mutation === 'create'} locked={mutation !== undefined}
        chargers={chargers} revision={reservationRevision}
        onDraftChange={setDraft} tryStartSubmission={() => tryStartMutation('create')}
        onFinishSubmission={finishMutation} onCreated={reservationCreated}
        onReservationsChanged={reservationsChanged}
      />
      <MyReservations
        identity={identity.state} onRetry={identity.retry} now={now}
        chargers={chargers}
        locked={mutation !== undefined} revision={reservationRevision} revisionRead={revisionRead}
        tryStartCancellation={() => tryStartMutation('cancel')} onFinishCancellation={finishMutation}
        onReservationsChanged={reservationsChanged}
      />
    </>
  )
}

export default App
