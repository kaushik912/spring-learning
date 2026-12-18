# DECISIONS

Format: decision - why - date. Don't re-litigate settled ones.

## Settled
- Lock strategy is switchable via Strategy pattern (NoLock/Pessimistic/Optimistic/RedisHold), benchmarked in README - shows depth, not "picked one" - 2026-10-26
- Modular monolith first (gRPC/microservices cut) - scope control - 2026-10-26
- Messaging: Kafka (KRaft, no Zookeeper) - industry-relevant, simpler ops w/o ZK - 2026-10-26
- Architecture: monolith + separate notification consumer - shows async boundary w/o microservice sprawl - 2026-10-26
- Frontend: Vite - SPA enough, no SSR need - 2026-10-26
- Auth: self-issued JWT first (Keycloak/OAuth2 maybe later) - scope control - 2026-10-26
- Strategy switching: runtime admin endpoint + per-request benchmark param (both) - needed for benchmarks - 2026-10-26
- Docker: OK to use for this project (Postgres/Redis/Kafka/Testcontainers) - user confirmed 2026-10-26. Still stop-and-tell before heavy/long-running steps.
- Strategy override + `/admin/*` exist only under `benchmark` profile; default strategy via `ticketing.booking.default-strategy` (PESSIMISTIC) - keeps prod surface clean - 2026-11-02
- Benchmarks exclude NO_LOCK (unique index turns its races into errors; double-booking is proven in the concurrency test instead) - 2026-11-02
- `dev` profile uses Flyway `out-of-order=true` so schema migrations below seed V1000 apply on existing dev DBs - 2026-11-02
- Benchmark finding (not a change): with IDENTITY ids + partial unique index, optimistic never retries (index rejects loser before `@Version` check). Kept index as backstop - correctness over showing retries - 2026-11-02
- Removed `uq_booking_active_seat` (V1 edited in place, DB recreated) so optimistic conflicts/retries are visible in the demo; supersedes the backstop decision above - 2026-12-18
- Removed benchmark mode (`bench/`, `/admin/*`, `benchmark` profile, `?strategy=`, runtime switching): tests cover correctness, demo stays simple. Latency numbers dropped with it. Supersedes the benchmark/switching entries here - 2026-12-18
- k6 must run natively (docker k6 can't reach WSL-hosted app under Docker Desktop) - 2026-11-02
- Checkout idempotency via DB table `idempotency_keys` inserted in same tx as confirm; same key+different body -> 422; declined payment rolls back key - 2026-11-02
- Events go through a polling transactional outbox (table + `@Scheduled` poller, SKIP LOCKED) - fixes commit-vs-send dual write; at-least-once. Debezium CDC rejected for now (Connect + replication slot + heavier tests); keep as documented upgrade path - 2026-11-02
- DLT named `booking-events.DLT` explicitly (Spring Kafka 4 default is `-dlt`) - 2026-11-02
- Auth: self-issued HS256 JWT via spring-security oauth2-resource-server (Nimbus); `role` claim -> `ROLE_*`; register always USER, admins promoted in DB; user id taken from JWT sub, body `userId` honoured only unauthenticated (benchmark profile, which is permitAll + rate limit off) - 2026-11-04
- Default seat-lock strategy = `REDIS_HOLD` (only one producing HELD bookings; needed for hold->pay UI flow). Others stay selectable via benchmark profile - 2026-11-04
- Benchmark isolation: own Postgres DB `ticketing_bench` + Redis db 1; `/admin/cleanup` called by `bench/run.sh` on exit - 2026-11-04
- UI: Vite React TS, token in localStorage, countdown client-side (no `expiresAt` in API yet) - 2026-11-04
- Rate limit: Redis fixed-window INCR/EXPIRE per user on POST /bookings, 10/min, 429 - 2026-11-04

- Build: Maven, Java 21, base package `com.kaushik.ticketing` - 2026-10-26

## Open
- none
