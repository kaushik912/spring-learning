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

Default strategy is `REDIS_HOLD` (`ticketing.booking.default-strategy`); it's the only one that produces a 5-minute `HELD` booking, which the pay step needs. The other strategies are selectable under the benchmark profile.

## Benchmark mode

Profile `benchmark` adds `/admin/*` and the `?strategy=` override on `POST /bookings`. Neither exists without it.

The benchmark profile uses its own Postgres DB `ticketing_bench` and Redis db 1, so it never touches dev data.

```bash
bench/setup-db.sh   # once: creates ticketing_bench in the compose Postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,benchmark
curl -XPUT 'localhost:8080/admin/strategy?type=OPTIMISTIC'      # switch while idle
curl -XPOST 'localhost:8080/admin/reset?users=100&seats=1000'   # clean slate, returns firstSeatId
curl localhost:8080/admin/stats                                 # winners, double-bookings, OCC conflicts, peak DB conns
curl localhost:8080/actuator/metrics/booking.reserve?tag=strategy:OPTIMISTIC   # Micrometer timer
```

Load test (needs native [k6](https://grafana.com/docs/k6/)):

```bash
bench/run.sh        # all strategies x {high, low} contention -> bench/results/, prints tables; POSTs /admin/cleanup on exit
```

- **High contention:** 100 users hit the same seat simultaneously, 20 rounds (20 different seats, 500ms apart). Correct result: exactly 20 winners.
- **Low contention:** 100 users, 1000 seats, disjoint seats. Correct result: exactly 1000 winners.

## Results

Measured **with** the `uq_booking_active_seat` unique index, since removed; not re-run.

Single run each (after warmup), k6 v2.3.0 on WSL2, app + Postgres 16 + Redis 7 on one machine, Hikari pool = 10. Raw data in `bench/results/`.

### High contention (100 users race for 1 seat, 20 rounds)

| Strategy | Winners (expected) | Double-booked | Failed | p50 ms | p95 ms | p99 ms | req/s | OCC conflicts | Peak DB conns |
|---|---|---|---|---|---|---|---|---|---|
| PESSIMISTIC | 20 (20) | 0 | 0 | 121.8 | 210.9 | 268.0 | 169 | 0 | 10/10 |
| OPTIMISTIC | 20 (20) | 0 | 0 | 69.6 | 134.8 | 157.6 | 172 | 0 | 10/10 |
| REDIS_HOLD | 20 (20) | 0 | 0 | 48.0 | 112.0 | 142.9 | 172 | 0 | 1/10 |

### Low contention (100 users, 1000 seats, disjoint)

| Strategy | Winners (expected) | Double-booked | Failed | p50 ms | p95 ms | p99 ms | req/s | OCC conflicts | Peak DB conns |
|---|---|---|---|---|---|---|---|---|---|
| PESSIMISTIC | 1000 (1000) | 0 | 0 | 112.2 | 208.7 | 224.6 | 795 | 0 | 10/10 |
| OPTIMISTIC | 1000 (1000) | 0 | 0 | 113.3 | 212.0 | 228.4 | 749 | 0 | 10/10 |
| REDIS_HOLD | 1000 (1000) | 0 | 0 | 142.8 | 282.2 | 333.3 | 562 | 0 | 10/10 |

### Takeaways

- **Correctness:** all three strategies: zero double-bookings, exactly the expected winners, zero errors.
- **High contention:** REDIS_HOLD is best (p50 48ms vs 122ms for pessimistic) and uses 1 DB connection at peak: losers are rejected in Redis and never touch Postgres. Pessimistic is slowest because losers queue on the row lock while holding a connection (pool saturated).
- **Low contention:** pessimistic and optimistic are equivalent within noise. REDIS_HOLD is ~25% slower: extra Redis round trip plus an extra write, with no contention to save.
- **Hypothesis "optimistic wins low, pessimistic wins high" not confirmed.** Optimistic did not lose at high contention, and showed no edge at low.
- **OCC conflicts = 0 even at high contention:** `Booking` uses `IDENTITY`, so Hibernate inserts immediately; the partial unique index (`uq_booking_active_seat`) rejects the loser before the `@Version` check at flush. The DB backstop short-circuits optimistic locking, so it acts like "unique constraint + fail fast". Retries never fire here.
- **Caveats:** high-contention req/s is pacing-bound (20 rounds x 500ms), not a throughput measure; compare latencies. Single run, no confidence intervals; client, app and DBs share one machine, and the 10-connection pool dominates latency at 100 VUs.
