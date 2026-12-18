# ARCHITECTURE (what exists NOW - update at end of each phase)

Phases 1-4 done. Phase 5 (Dockerfiles, full compose, CI, README polish) remaining.

## Flow
register/login (JWT) -> browse events/seats (public) -> `POST /bookings` (HELD, 5 min, Redis `SET NX EX` + DB row) -> `POST /checkout` + `Idempotency-Key` (mock payment, seat BOOKED, booking CONFIRMED, `outbox` row in same tx) -> `OutboxPoller` -> Kafka `booking-events` -> `NotificationConsumer` logs fake email (retry + `booking-events.DLT`).

## Components
- Spring Boot 4.1.2, Java 21, Maven, base package `com.kaushik.ticketing`.
- Postgres 16 (Flyway V1-V4, `ddl-auto=validate`), Redis 7, Kafka KRaft (`apache/kafka:3.8.0`), all in `docker-compose.yml` (host ports 5433 / 6380 / 9092; WSL Postgres owns 5432, WSL Redis owns 6379).
- React + TS (Vite) in `ui/`: login/register, event list, seat map, hold countdown (from server `expiresAt` in the `POST /bookings` response; cosmetic, client clock vs server clock), pay. Token in localStorage. Dev server :5173, API base `VITE_API_URL` (default :8080).

## Packages
- `event`: entities/repos/service, public `GET /events`, `/events/{id}`, `/events/{id}/seats`.
- `booking`: `SeatLockStrategy` x4 (NoLock, Pessimistic, Optimistic, RedisHold), `StrategyRegistry` (default `REDIS_HOLD`), `BookingService` (Micrometer `booking.reserve`), `POST /bookings` (`BookingDto` includes `expiresAt`, null for non-hold strategies), `HoldSweeper` (expired HELD -> CANCELLED, frees seat). No unique index on active bookings (removed for demo); strategy locks / `@Version` prevent double-booking.
- `checkout`: `POST /checkout`; idempotency via `idempotency_keys` (same key+body replays, different body 422, declined payment -> 402 and key rolls back).
- `payment`: `PaymentProvider` + `MockPaymentProvider`.
- `messaging`: `Outbox` (written in checkout tx), `OutboxPoller` (`@Scheduled`, `FOR UPDATE SKIP LOCKED`, at-least-once), `KafkaConfig` (topic, retry/backoff, DLT), `NotificationConsumer`, `OrderCompletedEvent`.
- `auth`: `SecurityConfig` (stateless HS256 JWT via oauth2-resource-server, `role` claim -> `ROLE_*`, CORS), `AuthController` (`/auth/register` always USER, `/auth/login`), `CurrentUser` (user id from JWT sub; body `userId` only honoured unauthenticated = benchmark profile).
- `common`: `GlobalExceptionHandler` (ProblemDetail), `RateLimiter` (Redis fixed window, 10 holds/user/min -> 429), `NotFoundException`.
- `benchmark` (profile `benchmark`): `/admin/strategy|reset|stats|cleanup`, `PoolSampler`. Uses own DB `ticketing_bench` + Redis db 1 (`bench/setup-db.sh`); security is permitAll and rate limit off. `bench/`: k6 script, `run.sh` (cleans up on exit), `summarize.py`.

## Authorization
Public: `/auth/**`, `GET /events/**`, `/actuator/health`. ADMIN: `/admin/**`, event writes (no such endpoints yet). Everything else: USER or ADMIN. Admins are promoted in the DB.

## Tests (20, Testcontainers)
`EventApiTest`, `SeatLockStrategyConcurrencyTest`, `BookingApiBenchmarkTest`, `StrategyRegistryTest`, `CheckoutKafkaIntegrationTest` (idempotency, outbox delivery, expiry, DLT), `AuthSecurityTest` (401/403/429, register/login). Each class spins its own containers; tests without Kafka set `spring.kafka.admin.auto-create=false`.

## Known gaps
- Hold expiry is enforced server-side (checkout checks `expires_at`, `HoldSweeper` cancels every 30s); the UI countdown only mirrors `expiresAt` and can drift by client clock skew.
- No admin endpoints to create events/seats yet; JWT secret defaults to a dev value (`JWT_SECRET` env overrides).
- Consumers must tolerate duplicate events (outbox is at-least-once).
