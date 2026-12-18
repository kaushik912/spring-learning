# STATUS (read this first)

Updated: 2026-11-02

## Now
- Phase: **1 DONE**; **2 DONE**; **3 DONE** (incl. polling outbox).
- Phase 4: **DONE** (backend + React UI verified in browser).
- Phase 5: Dockerfiles + full compose + CI + README written; compose stack VERIFIED (`docker compose up --build`, UI :3000, API :8080). Currently running.
- Next action: fresh-clone test (clone to temp dir, `docker compose down -v` first; ask user), push to see CI run, final ADR pass, user records GIF, optional Prometheus/Grafana.

## Blockers
- None. Benchmarks need native k6 (installed) and app run with `dev,benchmark`.

## Last session
- 2026-12-18: added `CONCEPT.md`; removed `uq_booking_active_seat` (see DECISIONS), dev DB recreated, 20 tests pass. Compose Redis host port -> 6380 (local WSL Redis owns 6379).
- Session 6: Phase 4. Backend: `auth` pkg (SecurityConfig, AuthController, CurrentUser), `RateLimiter`, 429 handler, CORS; +4 tests (AuthSecurityTest); 20 tests pass. UI in `ui/`. Fixes found in manual e2e: default strategy -> REDIS_HOLD, users sequence resync, benchmark isolated (own DB `ticketing_bench` + Redis db 1, `/admin/cleanup`, `bench/setup-db.sh`). Run app: `docker compose up -d`, `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`, `cd ui && npm run dev`.
- Session 5b: replaced AFTER_COMMIT publisher with polling transactional outbox (V4 `outbox`, `Outbox`, `OutboxPoller`); +1 test (unpublished row delivered later).
- Session 5: Phase 3. Kafka KRaft in compose, `messaging` pkg (event, publisher AFTER_COMMIT, `@KafkaListener` NotificationConsumer, retry+DLT `booking-events.DLT`), `payment` pkg (mock), `checkout` pkg (`POST /checkout` + Idempotency-Key, V3 migration). 15 tests pass (3 new, Testcontainers Kafka).
- Session 4: committed 2a. Added `StrategyRegistry`, `BookingService`/`BookingController` (`POST /bookings`), benchmark-profile `/admin/{strategy,reset,stats}` + `PoolSampler`, Micrometer timers, actuator, `bench/` (k6 script, run.sh, summarize.py), README. `dev` profile: flyway `out-of-order=true` (seed V1000 applied before V2 on existing dev DB). 12 tests pass. Benchmark run + README results recorded (REDIS_HOLD best at high contention; 0 OCC conflicts because unique index fires first).
- Session 3: RedisHold + HoldSweeper, V2 migration (`expires_at`), Redis in compose (port 6379), spring-data-redis; 7 tests pass.
- Session 2: added `booking` package (3 strategies, Booking entity, 409 handler) + `SeatLockStrategyConcurrencyTest`; all 5 tests pass.
- Session 1: all open decisions settled (see `DECISIONS.md`). Scaffolded Maven project, schema, events/seats read API, ProblemDetail handler, Testcontainers test (2 pass). Manual run verified; compose Postgres on port 5433 (WSL Postgres uses 5432).

## Docs map
- `PLAN.md` - roadmap + "done when" per phase (rarely changes)
- `DECISIONS.md` - choices made + open ones
- `ARCHITECTURE.md` - what exists in code now
- `phases/phase-1..5.md` - checklist + notes per phase (stubs exist for all; fill notes as you go)
- Original idea: `../portfolio1.md`

## Session protocol
- Start: read this file, then only the current phase file.
- End: update phase checklist, this file, `DECISIONS.md`; commit; then /clear.
