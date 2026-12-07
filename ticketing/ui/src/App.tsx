import { useCallback, useEffect, useState } from 'react'
import { api, ApiError, type Booking, type Checkout, type EventDto, type Seat, type Session } from './api'
import './App.css'

/** Whole seconds until the server-provided hold expiry (0 if missing or past). */
const secondsLeft = (b: Booking) =>
  b.expiresAt ? Math.max(Math.ceil((new Date(b.expiresAt).getTime() - Date.now()) / 1000), 0) : 0

function loadSession(): Session | null {
  try {
    const s = JSON.parse(localStorage.getItem('session') ?? 'null') as Session | null
    return s && new Date(s.expiresAt) > new Date() ? s : null
  } catch {
    return null
  }
}

function Login({ onLogin }: { onLogin: (s: Session) => void }) {
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')

  const submit = async (mode: 'login' | 'register') => {
    try {
      onLogin(await api[mode](email, password))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Network error')
    }
  }

  return (
    <form className="card" onSubmit={(e) => { e.preventDefault(); void submit('login') }}>
      <h2>Sign in</h2>
      <input type="email" placeholder="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
      <input type="password" placeholder="password (8+ chars)" value={password} minLength={8}
             onChange={(e) => setPassword(e.target.value)} required />
      {error && <p className="error">{error}</p>}
      <div className="row">
        <button type="submit">Login</button>
        <button type="button" className="secondary" onClick={() => void submit('register')}>Register</button>
      </div>
    </form>
  )
}

function SeatMap({ session, event, onBack }: { session: Session; event: EventDto; onBack: () => void }) {
  const [seats, setSeats] = useState<Seat[]>([])
  const [booking, setBooking] = useState<Booking | null>(null)
  const [left, setLeft] = useState(0)
  const [receipt, setReceipt] = useState<Checkout | null>(null)
  const [error, setError] = useState('')

  const refresh = useCallback(() => api.seats(event.id).then(setSeats).catch(() => setError('Failed to load seats')), [event.id])
  useEffect(() => { void refresh() }, [refresh])

  useEffect(() => {
    if (!booking) return
    const t = setInterval(() => {
      const remaining = secondsLeft(booking)
      if (remaining <= 0) {
        setBooking(null)
        setError('Hold expired')
        void refresh()
      }
      setLeft(remaining)
    }, 500)
    return () => clearInterval(t)
  }, [booking, refresh])

  const hold = async (seat: Seat) => {
    setError('')
    try {
      const b = await api.hold(session.token, seat.id)
      if (b.status !== 'HELD') {
        setError(`Seat booked as ${b.status} without payment (server default strategy is not REDIS_HOLD)`)
        void refresh()
        return
      }
      setBooking(b)
      setLeft(secondsLeft(b))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Network error')
    }
    void refresh()
  }

  const pay = async () => {
    if (!booking) return
    setError('')
    try {
      // key is per booking so a retry after a network blip can't double-charge
      setReceipt(await api.checkout(session.token, booking.id, `checkout-${booking.id}`))
      setBooking(null)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Network error')
    }
    void refresh()
  }

  const rows = Object.entries(
    seats.reduce<Record<string, Seat[]>>((acc, s) => ((acc[s.rowLabel] ??= []).push(s), acc), {}),
  )
  const held = seats.find((s) => s.id === booking?.seatId)

  return (
    <div>
      <button className="secondary" onClick={onBack}>← Events</button>
      <h2>{event.name} <small>{event.venue}</small></h2>
      {error && <p className="error">{error}</p>}
      {receipt && <p className="ok">Paid ${receipt.amount} · ref {receipt.paymentRef} · booking #{receipt.bookingId} confirmed</p>}
      {booking && (
        <div className="card">
          Seat {held ? `${held.rowLabel}${held.seatNo}` : booking.seatId} held ·{' '}
          <b>{Math.floor(left / 60)}:{String(left % 60).padStart(2, '0')}</b> left
          <button onClick={() => void pay()}>Pay ${held?.price}</button>
        </div>
      )}
      <div className="legend"><span className="seat AVAILABLE" /> available <span className="seat HELD" /> held <span className="seat BOOKED" /> sold</div>
      {rows.map(([row, rs]) => (
        <div className="seat-row" key={row}>
          <span className="row-label">{row}</span>
          {rs.map((s) => (
            <button key={s.id} className={`seat ${s.id === booking?.seatId ? 'MINE' : s.status}`}
                    disabled={s.status !== 'AVAILABLE' || !!booking} title={`${row}${s.seatNo} · $${s.price}`}
                    onClick={() => void hold(s)}>{s.seatNo}</button>
          ))}
        </div>
      ))}
    </div>
  )
}

export default function App() {
  const [session, setSession] = useState<Session | null>(loadSession)
  const [events, setEvents] = useState<EventDto[]>([])
  const [selected, setSelected] = useState<EventDto | null>(null)

  useEffect(() => { void api.events().then(setEvents).catch(() => {}) }, [])

  const login = (s: Session) => { localStorage.setItem('session', JSON.stringify(s)); setSession(s) }
  const logout = () => { localStorage.removeItem('session'); setSession(null); setSelected(null) }

  return (
    <main>
      <header>
        <h1>Ticketing</h1>
        {session && <span>{session.role} #{session.userId} <button className="secondary" onClick={logout}>Logout</button></span>}
      </header>
      {!session ? <Login onLogin={login} />
        : selected ? <SeatMap session={session} event={selected} onBack={() => setSelected(null)} />
        : (
          <ul className="events">
            {events.map((e) => (
              <li key={e.id} className="card" onClick={() => setSelected(e)}>
                <b>{e.name}</b> · {e.venue} · {new Date(e.startsAt).toLocaleString()}
              </li>
            ))}
          </ul>
        )}
    </main>
  )
}
