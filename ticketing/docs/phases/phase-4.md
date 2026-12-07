# Phase 4: Security + UI

Status: DONE (2026-11-04), UI verified manually in browser
Done when: user logs in, picks seat, pays in browser.

## Checklist
- [x] Spring Security + JWT (register/login, token filter)
- [x] RBAC: ADMIN (publish events, manage seats, strategy switch), USER (book) (no event-write endpoints exist yet; rules in place for POST/PUT/DELETE /events/**)
- [x] Redis rate limit on seat-hold endpoint
- [x] React + TS (Vite) app scaffold (`ui/`, `npm run dev` -> :5173, API base `VITE_API_URL` default :8080)
- [x] Event list + seat map grid (available/held/sold)
- [x] Hold seat -> countdown timer (5 min) -> checkout (countdown is client-side from hold time; BookingDto has no expiresAt)
- [x] Login UI + token handling (token in localStorage)
- [x] Manual e2e in browser
- [x] CORS config (origin localhost:5173)
- [ ] Keep UI thin; don't over-invest

## Notes
- Boot 4 starters: `spring-boot-starter-security`, `-oauth2-resource-server`, test `-security-test` (`jwt()` post-processor).
- Tests w/o Kafka broker: set `spring.kafka.admin.auto-create=false` + listener auto-startup false, else KafkaAdmin retry stalls ~7 min.
- Auth/Checkout tests send JWT via `jwt()`; benchmark profile stays open.
- Gotcha: default strategy was PESSIMISTIC (confirms instantly, no HELD) -> UI showed sold; default now `REDIS_HOLD` in application.properties.
- Gotcha: benchmark reset inserted users with explicit ids, desyncing `users_id_seq` (register 409'd); reset now setval's. Benchmark now isolated (own DB + Redis db 1).
- UI: Vite+React+TS in `ui/`; API: POST /auth/login|register -> {token,userId,role,expiresAt}; hold = POST /bookings {seatId} (HELD, 5 min); pay = POST /checkout {bookingId} + Idempotency-Key.
