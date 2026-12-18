# Flash Sale Ticket Booking: System View

**The challenge:** thousands click "Book" on the same seats at the same moment.

Three goals:
1. **Never sell a seat twice**
2. **Survive the spike** (don't let everyone hit the database)
3. **Never lose a paid booking's notification**

## The big picture

```
                    POST /bookings  (hold a seat for 5 min)
User ──► [1 Rate limit] ──► [2 Redis hold] ──► [3 Database]
              │ 429              │ 409              seat = HELD
              ▼                  ▼
          spammer out        losers out   (never touch the DB)

                    POST /checkout  (pay)
         DB transaction: seat BOOKED + booking CONFIRMED + [4 outbox row]
                                                                │
                                   poller ──► Kafka ──► [5 consumer: email]
                                                             │ keeps failing
                                                             ▼
                                                   DLT (Dead Letter Topic)
```

**One line:** *filter early, lock correctly, publish reliably.*

---

## 1. Rate limiting: stop spammers first

```
key = "ratelimit:hold:" + userId + currentMinute
count = Redis INCR key
if count > 10: reject with 429
```

- **Why Redis:** fast, and shared by all app instances.
- **Limit of this:** stops one user spamming, not a crowd of different users.
- **Trade-off:** fixed window allows a 2x burst at the minute boundary.

**Code:** [RateLimiter](src/main/java/com/kaushik/ticketing/common/RateLimiter.java), called from [BookingController](src/main/java/com/kaushik/ticketing/booking/BookingController.java)

**Proof:** `holdEndpointIsRateLimitedPerUser` in [AuthSecurityTest](src/test/java/com/kaushik/ticketing/auth/AuthSecurityTest.java): limit set to 3, 5 requests → 2 get 429.

---

## 2. Locking: one seat, one winner

### The problem

```
A: read seat → AVAILABLE
B: read seat → AVAILABLE     // A has not written yet
A: book
B: book                      // sold twice
```

"Check, then act" is not atomic.

### Three fixes

**Pessimistic:** wait your turn.
```
SELECT * FROM seats WHERE id=? FOR UPDATE    // others wait here
if AVAILABLE: book
COMMIT                                       // lock released
```

**Optimistic:** try, and detect the clash.
```
repeat up to 3 times:                       // each attempt = new transaction
  read seat                                 // version = 5
  if not AVAILABLE: 409, stop
  INSERT booking
  UPDATE seats SET status='BOOKED', version=6
    WHERE id=? AND version=5                // runs at commit
  1 row  → success, stop
  0 rows → rollback (booking too), try again
all 3 failed: 409
```

Loser usually: attempt 1 clashes → attempt 2 reads BOOKED → 409.

**Redis hold (default):** reject before the database.
```
ok = SET seat:hold:{id} userId NX EX 300     // NX: only if free, EX: expires in 5 min
if not ok: 409
else: DB transaction: seat = HELD, booking = HELD
      on error: DEL key
```

| Strategy | Losers | Use when |
|---|---|---|
| Pessimistic | wait, holding a DB connection | conflicts common, simplicity matters |
| Optimistic | fail at commit | conflicts rare |
| Redis hold | rejected in Redis | **flash sale** |

In the [benchmark](README.md#results) (100 users, 1 seat): median 48 ms for Redis hold vs 122 ms for pessimistic, and 1 DB connection at peak vs 10. (Single local run, before the unique index was removed.)

### Abandoned holds

```
every 30s: expired HELD booking → CANCELLED, seat → AVAILABLE
```

Redis expires its own key; the sweeper cleans the database.

**Code:**
- [NoLockStrategy](src/main/java/com/kaushik/ticketing/booking/NoLockStrategy.java) (broken on purpose)
- [PessimisticStrategy](src/main/java/com/kaushik/ticketing/booking/PessimisticStrategy.java), [SeatRepository](src/main/java/com/kaushik/ticketing/event/SeatRepository.java) `findByIdForUpdate`
- [OptimisticStrategy](src/main/java/com/kaushik/ticketing/booking/OptimisticStrategy.java), [Seat](src/main/java/com/kaushik/ticketing/event/Seat.java) `@Version`
- [RedisHoldStrategy](src/main/java/com/kaushik/ticketing/booking/RedisHoldStrategy.java)
- [HoldSweeper](src/main/java/com/kaushik/ticketing/booking/HoldSweeper.java)

**Proof:** [SeatLockStrategyConcurrencyTest](src/test/java/com/kaushik/ticketing/booking/SeatLockStrategyConcurrencyTest.java). 100 threads wait at a gate, then all book the same seat.

| Test | What it proves |
|---|---|
| `noLockDoubleBooks` | without a lock, **more than 1** winner |
| `pessimisticHasExactlyOneWinner` | 1 winner, 1 booking row |
| `optimisticHasExactlyOneWinner` | 1 winner, and version conflicts really happened |
| `redisHoldHasExactlyOneWinner` | 1 winner, hold key has a TTL |
| `sweeperReleasesExpiredHoldAndSeatCanBeReserved` | expired seat can be booked again |

---

## 3. Outbox: don't lose the event

### The problem (dual write)

```
commit booking to DB      ✓
send event to Kafka       ✗  app crashes → user paid, no email
```

Two systems can't share one transaction.

### The fix

```
// checkout transaction
save booking
INSERT INTO outbox (event)                 // both saved, or neither

// poller, every 1s
rows = SELECT unpublished FOR UPDATE SKIP LOCKED    // instances don't overlap
for row: send to Kafka, wait for ack, mark published
```

- Kafka down? Rows wait in the table and are sent later.
- Crash after send, before commit? Sent again. So delivery is **at-least-once**.

**Code:** [CheckoutService](src/main/java/com/kaushik/ticketing/checkout/CheckoutService.java), [Outbox](src/main/java/com/kaushik/ticketing/messaging/Outbox.java), [OutboxPoller](src/main/java/com/kaushik/ticketing/messaging/OutboxPoller.java), [outbox table](src/main/resources/db/migration/V4__outbox.sql)

---

## 4. Kafka: do slow work later

```
checkout responds immediately
consumer reads "booking-events" → sends email (fake: log)
on error: retry with backoff (0.5s, 1s, 2s ...)
still failing: move to booking-events.DLT, carry on
```

- **Why Kafka:** the buyer doesn't wait for the email, and a spike queues up instead of overloading the email service.
- **DLT (Dead Letter Topic):** parks bad messages so they don't block the ones behind.

**Code:** [KafkaConfig](src/main/java/com/kaushik/ticketing/messaging/KafkaConfig.java), [NotificationConsumer](src/main/java/com/kaushik/ticketing/messaging/NotificationConsumer.java)

**Proof for sections 3 and 4:** [CheckoutKafkaIntegrationTest](src/test/java/com/kaushik/ticketing/checkout/CheckoutKafkaIntegrationTest.java)

| Test | What it proves |
|---|---|
| `paidBookingTriggersNotificationAndReplayIsIdempotent` | pay → event published → consumed once, even if "Pay" is repeated |
| `unpublishedOutboxRowIsDeliveredLater` | a row never sent (crash) still gets delivered |
| `malformedMessageGoesToDeadLetterTopic` | bad message ends up in the DLT |

---

## Running the tests

Docker must be running.

```bash
./mvnw test -Dtest=SeatLockStrategyConcurrencyTest
./mvnw test -Dtest=CheckoutKafkaIntegrationTest#unpublishedOutboxRowIsDeliveredLater
```

---

## Revision Q&A

**Q1. Why isn't `@Transactional` alone enough to stop double booking?**
Under the default isolation (read committed), two transactions can both read AVAILABLE. You need a row lock or a version check.

**Q2. Pessimistic or optimistic?**
Pessimistic when clashes are frequent: others wait. Optimistic when clashes are rare: no waiting, but losers fail late and may retry.

**Q3. What would you use for a flash sale, and why?**
Redis hold. Losers are rejected in memory, so the database only sees likely winners.

**Q4. Redis loses a hold key. Can the seat be sold twice?**
A second user can get past Redis, but the database still checks seat status and version. Redis is a filter; the database is the truth.

**Q5. A user holds a seat and never pays?**
The Redis key expires after 5 minutes, and the sweeper frees the seat in the database.

**Q6. Rate limiting vs locking?**
Rate limiting controls how often one user may try. Locking decides who wins.

**Q7. Why not send to Kafka directly after saving?**
The app can crash between the two. The outbox saves the event in the same transaction as the booking.

**Q8. Is the outbox exactly-once?**
No, at-least-once. Consumers should be idempotent. This demo's email consumer isn't, so a duplicate email is possible.

**Q9. Why `FOR UPDATE SKIP LOCKED` in the poller?**
Several app instances can poll at once; each skips rows another has locked.

**Q10. What happens to a message that always fails?**
Retried with backoff, then sent to the DLT for someone to inspect and replay.

**Q11 (Medium). Your locking code has a bug. Can the database still stop a double booking?**
Yes, with a partial unique index on the `bookings` table:

```sql
CREATE UNIQUE INDEX uq_booking_active_seat
    ON bookings (seat_id)
    WHERE status <> 'CANCELLED';     -- one active booking per seat
```

- The second active booking for a seat fails at INSERT.
- Why "partial": a cancelled booking must not block rebooking.
- Not in this demo: it rejects the loser before the optimistic version check, hiding it.
