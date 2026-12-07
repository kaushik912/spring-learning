# Phase 1: Foundation

Status: DONE (2026-10-26).
Done when: `GET /events/{id}/seats` works on Postgres.

## Checklist
- [x] Docker OK from user? Yes (2026-10-26)
- [x] Build tool/Java/package: Maven, 21, `com.kaushik.ticketing`
- [x] `docker-compose.yml` with Postgres only (Redis/Kafka added in later phases)
- [x] Spring Initializr (Boot 4.1.2): Web, Data JPA, PostgreSQL, Flyway, Lombok, Validation
- [x] Flyway `V1__init_schema.sql`: users, events, seats, bookings (partial unique index: one non-cancelled booking per seat)
- [x] Entities + repositories (Event, Seat; User/Booking entities deferred to Phase 2/auth)
- [x] DTOs (records with static `from`; no mapper lib)
- [x] Endpoints: list events, get event, list seats for event
- [x] `@RestControllerAdvice` returning RFC 7807 ProblemDetail
- [x] `ddl-auto=validate` (never update)
- [x] Seed data for dev (`db/seed/V1000__dev_seed.sql`, via `dev` profile)
- [x] Integration test (Testcontainers) - `EventApiTest`
- [x] Manual run: `docker compose up -d` + `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`, curl endpoints (verified 200s + 404 ProblemDetail)

## Notes
- Boot 4: test starters renamed (`spring-boot-starter-webmvc-test`), `AutoConfigureMockMvc` in `org.springframework.boot.webmvc.test.autoconfigure`, Testcontainers 2.x (`org.testcontainers.postgresql.PostgreSQLContainer`, artifact `testcontainers-postgresql`).
- Test named `*Test` (surefire only; `*IT` isn't picked up w/o failsafe). ~43s, mostly container start.
- `Seat.version` (@Version) present for Phase 2 optimistic strategy.
- Gotcha: WSL has its own Postgres on 5432 -> compose maps 5433 (else "password authentication failed").
- Seed lives in separate Flyway location so prod/test-default has no fake data.

## Commands
- DB: `docker compose up -d`
- Run: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`
- Test: `./mvnw verify`
