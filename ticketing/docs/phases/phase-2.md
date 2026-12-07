# Phase 2: Concurrency strategies + benchmark

Status: DONE (2a + 2b, benchmark run, README table).
Done when: concurrency test green + README comparison table.
Tip: split into 2 sessions: 2a (strategies + tests), 2b (benchmark + README).

## 2a: Strategies + tests
- [x] `SeatLockStrategy` interface: `reserve(seatId, userId)`
- [x] `NoLockStrategy` (naive read-then-write; shows double-booking)
- [x] `PessimisticStrategy` (`SELECT ... FOR UPDATE`)
- [x] `OptimisticStrategy` (`@Version` + retry on `OptimisticLockException`)
- [x] `RedisHoldStrategy` (`SET NX EX 300`) + `expires_at` in DB + scheduled sweeper
- [x] DB unique constraint as backstop (all but NoLock) - `uq_booking_active_seat` from V1
- [x] Switching: `StrategyRegistry` (`AtomicReference`), `PUT /admin/strategy`, `?strategy=` on `POST /bookings`; both benchmark profile only
- [x] `POST /bookings` endpoint + `BookingService`; `BookingApiBenchmarkTest`, `StrategyRegistryTest` (12 tests total green)
- [x] Testcontainers: 100 threads, 1 seat -> exactly 1 winner (NoLock expected to fail = proof)
- [x] Add RedisHold to the concurrency test + sweeper test

## Notes (2a so far)
- Package `com.kaushik.ticketing.booking`. `Booking` entity mapped; `User` not (not needed yet).
- NoLock uses raw `JdbcClient`, no tx, 20ms sleep in race window (JPA `@Version` would otherwise protect it). Test drops `uq_booking_active_seat` for NoLock only, restores after, since the index would mask double-booking.
- Pessimistic/Optimistic map `DataIntegrityViolationException` (unique backstop) -> `SeatUnavailableException` (409 ProblemDetail).
- Optimistic: 3 attempts, retry only on `ObjectOptimisticLockingFailureException`; the retry re-reads and sees BOOKED.
- Test: `SeatLockStrategyConcurrencyTest` (5 tests, ~30s; Postgres + Redis containers).
- RedisHold: `SET NX EX` key `seat:hold:{seatId}` wins; winner inserts HELD booking (`expires_at`, V2 migration) + seat HELD. On DB failure the key is deleted. TTL configurable `ticketing.hold.ttl` (default PT5M).
- `HoldSweeper` (`@Scheduled`, `ticketing.hold.sweep-interval` default PT30S): one CTE cancels expired HELD bookings + frees seats (version bump), then deletes Redis keys.
- Known gap: if the Redis key expires before the sweeper runs, the next hold wins Redis but hits the unique index -> 409 until the sweep. Acceptable (DB stays correct).
- Testcontainers GenericContainer(redis) needs a log wait strategy; default port wait times out on this WSL setup.
- Hold -> CONFIRMED transition is Phase 3 (checkout).

## 2b: Benchmark + README
- [x] Micrometer timers tagged by strategy (`booking.reserve`, tags strategy+outcome; `booking.optimistic.conflicts` counter)
- [x] k6 scripts: `bench/booking.js` high (100 users/1 seat x 20 rounds), low (100 users/1000 seats, disjoint)
- [x] Run `bench/run.sh` and record: winners, p50/p95/p99, req/s, OCC conflicts, peak conns (results in `bench/results/`)
- [x] README comparison table + takeaways (2026-11-02). Finding: unique index fires before `@Version` check (IDENTITY insert is immediate) -> 0 OCC conflicts/retries; REDIS_HOLD best at high contention (1 DB conn), ~25% slower at low.
- Benchmark notes: NO_LOCK excluded from load runs (unique index turns races into errors, not double-bookings). `/admin/reset` recreates 1000 `BENCH` seats on event 1. Docker k6 image can't reach the WSL-hosted app (Docker Desktop), so `run.sh` needs native k6.

## Notes
- Don't switch strategy mid-flight (Redis hold and DB lock unaware of each other); switch when idle.
- Expect: optimistic wins low contention, pessimistic wins high. Verify, don't assume.
- Needs Docker (Redis, Testcontainers): ask user first.
