# Phase 3: Checkout + Kafka

Status: DONE incl. polling outbox (2026-11-02)
Done when: paid booking triggers email log in consumer.

## Design (refined)
- Flow: `POST /bookings` (HELD, 5 min) -> `POST /checkout` (Idempotency-Key header) -> mock payment -> booking CONFIRMED -> `OrderCompletedEvent` on `booking-events` -> `NotificationConsumer` logs fake email.
- Mock payment: in-process `PaymentProvider` interface + `MockPaymentProvider` (configurable fail rate / amount rule). Sync for now; webhook variant optional.
- Idempotency: table `idempotency_keys(key PK, request_hash, response_json, created_at)` (V3 migration). Replay with same key+body returns stored response; same key + different body -> 422.
- Checkout must verify booking is HELD, not expired, owned by user. Expired/cancelled -> 409.
- Events: `OrderCompletedEvent(bookingId, userId, seatId, eventId, occurredAt)` JSON, key = bookingId.
- Consumer: same app, separate `@Component` (own consumer group `notifications`), enabled by property so it can split out later.
- Retry: `DefaultErrorHandler` + exponential backoff, then `DeadLetterPublishingRecoverer` -> `booking-events.DLT`.
- Outbox (optional, do last): `outbox` table written in checkout tx, poller publishes. Skip unless time.
- Hold expiry: already done in Phase 2 (`HoldSweeper`, `ticketing.hold.ttl=PT5M`); only need test that checkout after expiry is rejected.

## Checklist
- [x] Kafka (KRaft) in compose; topic `booking-events` (+ DLT)  **[Docker: ask first]**
- [x] Add spring-kafka + testcontainers-kafka deps
- [x] V3 migration: `idempotency_keys`
- [x] Mock payment provider
- [x] Checkout endpoint with idempotency key (replay returns same result)
- [x] Hold expiry (5 min) releases seat if unpaid (Phase 2)
- [x] Test: checkout after hold expiry -> 409
- [x] Publish `OrderCompletedEvent` on payment success
- [x] Notification consumer (`@KafkaListener`) logs fake email/ticket
- [x] Retry w/ backoff + dead-letter topic
- [x] Optional: outbox pattern (publish atomically with DB commit)
- [x] Test: paid booking -> consumer receives event (Testcontainers Kafka)

## Notes
- Needs Docker (Kafka compose + Testcontainers): ask user first.
- `BookingController` takes userId from body until auth lands.
- Boot 4.1.2: starter is `spring-boot-starter-kafka`; Jackson 3 (`tools.jackson.databind.ObjectMapper`); TC `testcontainers-kafka` + `org.testcontainers.kafka.KafkaContainer`.
- Spring Kafka 4 default DLT name is `<topic>-dlt`, not `.DLT`; pinned via explicit destination resolver in `KafkaConfig`.
- Outbox (V4): checkout inserts `outbox` row in same tx (`Outbox.add`, MANDATORY propagation); `OutboxPoller` (`@Scheduled`, 1s, `FOR UPDATE SKIP LOCKED`, awaits each send, rolls back batch on failure) publishes. At-least-once -> consumers must tolerate dupes. Debezium CDC = documented upgrade path, not built.
- Pessimistic/optimistic strategies create CONFIRMED bookings directly, so checkout (needs HELD) only applies to REDIS_HOLD default flow.
- Declined payment -> 402, tx rolls back incl. idempotency key (retry w/ same key OK).
- Each test class spins own containers (~45s each); full suite ~4 min.
