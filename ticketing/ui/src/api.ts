const BASE = import.meta.env.VITE_API_URL ?? 'http://localhost:8080'

export type Session = { token: string; userId: number; role: string; expiresAt: string }
export type EventDto = { id: number; name: string; venue: string; startsAt: string }
export type Seat = { id: number; rowLabel: string; seatNo: number; price: number; status: string }
export type Booking = { id: number; seatId: number; userId: number; status: string; expiresAt: string | null }
export type Checkout = { bookingId: number; status: string; amount: number; paymentRef: string }

export class ApiError extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function call<T>(path: string, token: string | null, init: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json', ...(init.headers as Record<string, string>) }
  if (token) headers.Authorization = `Bearer ${token}`
  const res = await fetch(BASE + path, { ...init, headers })
  if (!res.ok) {
    const body = await res.json().catch(() => null)
    throw new ApiError(res.status, body?.detail ?? body?.message ?? res.statusText)
  }
  return res.json()
}

const post = (body: unknown): RequestInit => ({ method: 'POST', body: JSON.stringify(body) })

export const api = {
  login: (email: string, password: string) => call<Session>('/auth/login', null, post({ email, password })),
  register: (email: string, password: string) => call<Session>('/auth/register', null, post({ email, password })),
  events: () => call<EventDto[]>('/events', null),
  seats: (eventId: number) => call<Seat[]>(`/events/${eventId}/seats`, null),
  hold: (token: string, seatId: number) => call<Booking>('/bookings', token, post({ seatId })),
  checkout: (token: string, bookingId: number, key: string) =>
    call<Checkout>('/checkout', token, { ...post({ bookingId }), headers: { 'Idempotency-Key': key } }),
}
