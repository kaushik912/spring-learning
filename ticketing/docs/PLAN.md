# PLAN: Cloud-Scale Ticketing & Seat Reservation

## Goal
- Portfolio project proving production-grade backend skills (concurrency, transactions, async).
- Stack: Java 21, Spring Boot 3, Postgres, Redis, Kafka (KRaft), React+TS (Vite), Docker.

## Story / hook
- No double-booking under 100 concurrent users (demo + benchmark).
- 5-min seat hold that auto-expires.
- Async confirmation email via Kafka.
- One command: `docker-compose up --build`.

## Scope guards
- Modular monolith first; separate notification consumer only. No gRPC/microservices unless time allows.
- Frontend stays thin (seat grid, countdown, checkout).
- Fake payment provider with idempotency key.

## Phases (each ends demo-able)
1. **Foundation**: Spring Boot skeleton, Flyway `V1` (events, seats, bookings, users), list events/seats, `@ControllerAdvice` RFC 7807.
   - Done when: `GET /events/{id}/seats` works on Postgres.
2. **Concurrency strategies + benchmark**: `SeatLockStrategy` interface, 4 impls:
   - `NoLock` (shows double-booking), `Pessimistic` (`FOR UPDATE`), `Optimistic` (`@Version` + retry), `RedisHold` (`SET NX EX`, 5-min TTL + `expires_at` in DB + sweeper).
   - DB unique constraint = backstop (all but NoLock).
   - Switch: runtime admin endpoint (`AtomicReference`) + per-request `?strategy=` under `benchmark` profile only. Switch only when idle.
   - Testcontainers: 100 threads, 1 seat -> exactly 1 winner (except NoLock).
   - k6: high contention (100 users/1 seat) vs low (100 users/1000 seats). Measure winners, p50/p95/p99, req/s, retry rate, conn-pool use (Micrometer timers tagged by strategy).
   - Done when: concurrency test green + README comparison table.
   - Suggest splitting into 2 sessions: (2a) strategies + tests, (2b) benchmark + README table.
3. **Checkout + Kafka**: mock payment, idempotency, `OrderCompletedEvent` -> consumer sends fake email, DLT. Optional: outbox pattern.
   - Done when: paid booking triggers email log in consumer.
4. **Security + UI**: JWT + RBAC (admin publishes events), React seat map + countdown, Redis rate limit on lock endpoint.
   - Done when: user logs in, picks seat, pays in browser.
5. **Ship**: multi-stage Dockerfiles, full compose, GitHub Actions CI, Actuator+Prometheus/Grafana, README + diagram + GIF.
   - Done when: fresh clone + `docker-compose up --build` works.

## Lock-strategy cheat sheet
- Pessimistic: simple, correct; holds DB lock; queues on hot seats; can't do 5-min hold.
- Optimistic: no blocking; many retries/failures under high contention.
- Redis NX/TTL: fast + gives the hold; not durable alone.
- Expect: optimistic wins low contention, pessimistic wins high contention (verify with benchmark).

## Polish checklist
- Architecture diagram, README with GIF, ADRs (`DECISIONS.md`), CI, benchmark chart.
