# Seat select → Pay: flow

## 1. Select seat → `POST /bookings` (hold)
- JWT → userId; rate limit 10 holds/user/min (else 429)
- Default strategy `REDIS_HOLD`: Redis `SET seat:hold:{id} {user} NX EX 5m`; key exists → seat taken
- DB tx: seat available? → `markHeld()` → insert booking `HELD`, `expires_at = now+5m`
- DB failure (incl. unique index `uq_booking_active_seat`) → delete Redis key, conflict
- 201 + `bookingId`; UI starts client-side countdown

## 2. Pay → `POST /checkout` + `Idempotency-Key`
One DB tx in `CheckoutService.checkout`:
- Insert idempotency key (`ON CONFLICT DO NOTHING`); existing key → replay stored response (same hash), 422 (different body), 409 (in progress)
- Checks: booking exists (404), owned by caller (403), status `HELD` (409), not expired (409)
- Lock seat row (`findByIdForUpdate`)
- Mock `payments.charge()` → `paymentRef`; decline → rollback incl. key, 402, retry with same key OK
- `seat.markBooked()`, `booking.confirm()` → `CONFIRMED`
- Store response JSON on idempotency row
- Insert `outbox` row (`OrderCompletedEvent`, key = bookingId) in the same tx
- Commit → return response

## 3. Async after response
- `OutboxPoller` (1s): unpublished rows `FOR UPDATE SKIP LOCKED` → Kafka `booking-events`, await ack, set `published_at`; failure → batch rolls back, retried (at-least-once)
- `NotificationConsumer` (group `notifications`): logs fake email; failures retry w/ backoff → `booking-events.DLT`
- Consumers must tolerate duplicates

## Unhappy path
- Never paid: `HoldSweeper` → `HELD` past expiry → `CANCELLED`, seat freed; Redis key expires via TTL

## Why outbox
- Confirm + event saved atomically; Kafka down → nothing lost, published on recovery
