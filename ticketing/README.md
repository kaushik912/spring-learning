# Ticketing

Concert/event seat booking. Core problem: many users race for the same seat; exactly one must win.

## Seat-locking strategies

Switchable via the `SeatLockStrategy` interface (`booking` package):

| Strategy | Mechanism | Notes |
|---|---|---|
| `NO_LOCK` | read, sleep 20ms, write; no tx | Deliberately broken; proves double-booking. |
| `PESSIMISTIC` | `SELECT ... FOR UPDATE` | Requests queue on the seat row. |
| `OPTIMISTIC` | JPA `@Version` + 3 attempts | Loser fails at commit, retries, then sees BOOKED. |
| `REDIS_HOLD` | `SET NX EX 300` wins hold, then DB HELD booking | Losers never touch the DB. `HoldSweeper` frees expired holds. |

No DB unique index on active bookings (removed for the demo): each strategy's own lock is what prevents double-booking.

## Architecture

```mermaid
flowchart LR
  UI[React UI<br/>nginx :3000] -->|REST + JWT| API[Spring Boot API :8080]
  API -->|seats, bookings,<br/>idempotency keys, outbox| PG[(Postgres)]
  API -->|hold NX EX,<br/>rate limit| R[(Redis)]
  API -.->|poller publishes<br/>outbox rows| K{{Kafka<br/>booking-events}}
  K --> N[NotificationConsumer<br/>fake email]
  K -.->|retries exhausted| D{{booking-events.DLT}}
```

Flow: register/login (JWT) -> browse seats -> hold (5 min, Redis `SET NX EX` + `HELD` row) -> pay (`POST /checkout` + `Idempotency-Key`, mock payment) -> `CONFIRMED` + outbox row in the same transaction -> Kafka -> consumer logs an email. Details in `docs/ARCHITECTURE.md`, choices in `docs/DECISIONS.md`.

## Run

### Everything in Docker

```bash
docker compose up --build        # first build takes a few minutes
```

UI http://localhost:3000, API http://localhost:8080. Demo seed data (events + seats) is loaded on start. Register any user in the UI, pick a seat, pay.

### Local dev (app/UI outside Docker)

```bash
docker compose up -d postgres redis kafka               # Postgres :5433, Redis :6380, Kafka :9092
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev   # API :8080, seeds demo data
(cd ui && npm install && npm run dev)                   # UI :5173
./mvnw test                                             # needs Docker (Testcontainers)
```

### API quickstart

```bash
TOKEN=$(curl -s -XPOST localhost:8080/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"me@example.com","password":"password123"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["token"])')
BOOKING=$(curl -s -XPOST localhost:8080/bookings -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"seatId":1}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["id"])')
curl -XPOST localhost:8080/checkout -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: demo-1' \
  -H 'Content-Type: application/json' -d "{\"bookingId\":$BOOKING}"
```

Default strategy is `REDIS_HOLD` (`ticketing.booking.default-strategy`); it's the only one that produces a 5-minute `HELD` booking, which the pay step needs. To try another one, set that property and restart.

## Tests

`SeatLockStrategyConcurrencyTest` races 100 threads for one seat under each strategy. `CONCEPT.md` lists what each test proves.
