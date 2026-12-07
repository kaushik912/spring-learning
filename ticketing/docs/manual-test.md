# Manual test flow (through Phase 5)

Copy-paste top to bottom. Needs `curl` and `jq`. Seeded data (profile `dev`): events 1-2, seats 1-60 (event 1 = seats 1-30).

Two parts:
- **Part A: normal mode** (JWT auth, hold -> pay -> Kafka email, idempotency, rate limit, RBAC). This is what the UI uses.
- **Part B: benchmark mode** (strategy switching, races). Separate DB, no auth.

Fastest way to try the UI instead: `docker compose up --build`, open http://localhost:3000.

---

# Part A: normal mode

## A0. Start

Short hold TTL + fast sweeper so the expiry demo (A6) takes seconds:

```bash
cd ~/github_projs/portfolio-scratchpad/ticketing
docker compose up -d postgres redis kafka        # Postgres :5433, Redis :6379, Kafka :9092
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev \
  -Dspring-boot.run.arguments="--ticketing.hold.ttl=PT20S --ticketing.hold.sweep-interval=PT5S"
```

In another terminal:

```bash
export B=localhost:8080
curl -s $B/actuator/health          # {"status":"UP",...}
```

## A1. Public vs protected

```bash
curl -s $B/events | jq                                   # 200, public
curl -s $B/events/1/seats | jq '.[0:3]'                  # public, status AVAILABLE
curl -s $B/events/9999/seats | jq                        # 404 ProblemDetail
curl -s -i -XPOST $B/bookings -H 'Content-Type: application/json' -d '{"seatId":1}' | head -1   # 401 (no token)
```

## A2. Register / login

```bash
curl -s -XPOST $B/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"alice@example.com","password":"password123"}' | jq     # 201 {token,userId,role:"USER",expiresAt}
curl -s -i -XPOST $B/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"alice@example.com","password":"password123"}' | head -1 # 409 duplicate email
curl -s -i -XPOST $B/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"alice@example.com","password":"wrong-password"}' | head -1   # 401

login() { curl -s -XPOST $B/auth/login -H 'Content-Type: application/json' -d "{\"email\":\"$1\",\"password\":\"password123\"}" | jq -r .token; }
ALICE=$(login alice@example.com)
curl -s -XPOST $B/auth/register -H 'Content-Type: application/json' -d '{"email":"bob@example.com","password":"password123"}' >/dev/null
BOB=$(login bob@example.com)
```

(`password` must be 8-72 chars. Self-registration is always role USER.)

## A3. Hold -> pay

```bash
SEAT=$(curl -s $B/events/1/seats | jq '[.[]|select(.status=="AVAILABLE")][0].id')

HOLD=$(curl -s -XPOST $B/bookings -H "Authorization: Bearer $ALICE" -H 'Content-Type: application/json' -d "{\"seatId\":$SEAT}")
echo $HOLD | jq                    # 201 status HELD (user id comes from the token, not the body)
BID=$(echo $HOLD | jq .id)

curl -s -i -XPOST $B/bookings -H "Authorization: Bearer $BOB" -H 'Content-Type: application/json' \
  -d "{\"seatId\":$SEAT}" | head -1                                  # 409 seat taken

curl -s -XPOST $B/checkout -H "Authorization: Bearer $ALICE" -H 'Idempotency-Key: k-1' \
  -H 'Content-Type: application/json' -d "{\"bookingId\":$BID}" | jq # status CONFIRMED, amount, paymentRef
curl -s $B/events/1/seats | jq ".[]|select(.id==$SEAT)"             # BOOKED
```

Within a few seconds the **app log** shows the fake email from the Kafka consumer:
`EMAIL to user N: ticket for seat ... paid ...`

## A4. Idempotency + ownership

```bash
# replay: same key + same body -> identical response, no second charge/email
curl -s -XPOST $B/checkout -H "Authorization: Bearer $ALICE" -H 'Idempotency-Key: k-1' \
  -H 'Content-Type: application/json' -d "{\"bookingId\":$BID}" | jq

# same key, different booking -> 422
SEAT2=$(curl -s $B/events/1/seats | jq '[.[]|select(.status=="AVAILABLE")][0].id')
BID2=$(curl -s -XPOST $B/bookings -H "Authorization: Bearer $ALICE" -H 'Content-Type: application/json' -d "{\"seatId\":$SEAT2}" | jq .id)
curl -s -i -XPOST $B/checkout -H "Authorization: Bearer $ALICE" -H 'Idempotency-Key: k-1' \
  -H 'Content-Type: application/json' -d "{\"bookingId\":$BID2}" | head -1      # 422

# another user's booking -> 403
curl -s -i -XPOST $B/checkout -H "Authorization: Bearer $BOB" -H 'Idempotency-Key: k-bob' \
  -H 'Content-Type: application/json' -d "{\"bookingId\":$BID2}" | head -1      # 403

# already paid -> 409
curl -s -i -XPOST $B/checkout -H "Authorization: Bearer $ALICE" -H 'Idempotency-Key: k-2' \
  -H 'Content-Type: application/json' -d "{\"bookingId\":$BID}" | head -1       # 409
```

## A5. Rate limit + RBAC

```bash
# 10 holds per user per minute; the 11th+ is 429
for i in $(seq 1 12); do
  curl -s -o /dev/null -w "%{http_code} " -XPOST $B/bookings -H "Authorization: Bearer $BOB" \
    -H 'Content-Type: application/json' -d '{"seatId":99999}'
done; echo                                         # 404 x10, then 429 x2

# /admin/** needs ADMIN. A normal user is forbidden:
curl -s -i -XPUT "$B/admin/strategy?type=NO_LOCK" -H "Authorization: Bearer $ALICE" | head -1   # 403
# promote to ADMIN in the DB, log in again -> allowed (404 here: the /admin controller only exists in benchmark profile)
PGPASSWORD=ticketing psql -h localhost -p 5433 -U ticketing ticketing -c "update users set role='ADMIN' where email='alice@example.com'"
ADMIN=$(login alice@example.com)
curl -s -i -XPUT "$B/admin/strategy?type=NO_LOCK" -H "Authorization: Bearer $ADMIN" | head -1   # 404
```

## A6. Hold expiry (TTL 20s, sweeper 5s)

```bash
S=$(curl -s $B/events/1/seats | jq '[.[]|select(.status=="AVAILABLE")][0].id')
BID=$(curl -s -XPOST $B/bookings -H "Authorization: Bearer $ALICE" -H 'Content-Type: application/json' -d "{\"seatId\":$S}" | jq .id)
sleep 30
curl -s $B/events/1/seats | jq ".[]|select(.id==$S)"      # AVAILABLE again (booking row CANCELLED)
curl -s -i -XPOST $B/checkout -H "Authorization: Bearer $ALICE" -H 'Idempotency-Key: k-exp' \
  -H 'Content-Type: application/json' -d "{\"bookingId\":$BID}" | head -1      # 409 (not HELD)
```

## A7. Peek at DB, Redis, Kafka

```bash
PGPASSWORD=ticketing psql -h localhost -p 5433 -U ticketing ticketing \
  -c "select id,user_id,seat_id,status,expires_at from bookings order by id desc limit 10" \
  -c "select id,topic,msg_key,published_at from outbox order by id desc limit 5"
docker compose exec redis redis-cli --scan --pattern 'seat:hold:*'
docker compose exec redis redis-cli --scan --pattern 'ratelimit:hold:*'
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
  --topic booking-events --from-beginning --timeout-ms 5000                   # the OrderCompletedEvent JSON
```

Dead-letter topic `booking-events.DLT`: a malformed message ends up there after retries (covered by `CheckoutKafkaIntegrationTest`).

---

# Part B: benchmark mode

Profile `benchmark` uses its own Postgres DB `ticketing_bench` and Redis db 1, so it never touches Part A's data. Security is open (no tokens) and the rate limit is off; `userId` goes in the body.

## B0. Start

```bash
bench/setup-db.sh        # once: creates ticketing_bench
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,benchmark \
  -Dspring-boot.run.arguments="--ticketing.hold.ttl=PT20S --ticketing.hold.sweep-interval=PT5S"
export B=localhost:8080
```

## B1. Reset + book

`/admin/reset` also creates users 1..N and 1000 `BENCH` seats (ids from 61).

```bash
curl -s -XPOST "$B/admin/reset?users=20&seats=10"   # {"firstSeatId":61,"seats":10,"users":20}
curl -s $B/admin/strategy                            # {"strategy":"REDIS_HOLD"} (app default)

curl -s -XPUT "$B/admin/strategy?type=PESSIMISTIC"
curl -s -XPOST $B/bookings -H 'Content-Type: application/json' -d '{"seatId":1,"userId":1}' | jq   # 201 CONFIRMED
curl -s -i -XPOST $B/bookings -H 'Content-Type: application/json' -d '{"seatId":1,"userId":2}' | head -1   # 409
curl -s -i -XPOST $B/bookings -H 'Content-Type: application/json' -d '{}' | head -1                          # 400
```

## B2. Switch strategy

```bash
curl -s -XPUT "$B/admin/strategy?type=OPTIMISTIC"    # switch while idle
curl -s -XPOST $B/bookings -H 'Content-Type: application/json' -d '{"seatId":2,"userId":1}' | jq   # CONFIRMED

# per-request override (benchmark profile only):
curl -s -XPOST "$B/bookings?strategy=REDIS_HOLD" -H 'Content-Type: application/json' \
  -d '{"seatId":3,"userId":1}' | jq                  # status HELD
```

Valid types: `NO_LOCK`, `PESSIMISTIC`, `OPTIMISTIC`, `REDIS_HOLD`.

## B3. Race: 20 users, 1 seat (exactly one 201 expected)

```bash
for S in PESSIMISTIC OPTIMISTIC REDIS_HOLD; do
  curl -s -XPOST "$B/admin/reset?users=20&seats=10" >/dev/null
  curl -s -XPUT "$B/admin/strategy?type=$S" >/dev/null
  echo "== $S"
  seq 1 20 | xargs -P 20 -I{} curl -s -o /dev/null -w "%{http_code}\n" -XPOST $B/bookings \
    -H 'Content-Type: application/json' -d '{"seatId":5,"userId":{}}' | sort | uniq -c
  curl -s $B/admin/stats | jq -c '{bookings,doubleBookedSeats}'
done
# each: 1 x 201, 19 x 409, bookings=1, doubleBookedSeats=0
```

(`NO_LOCK` + the unique index returns 500s instead of double-booking; the double-booking proof is in `SeatLockStrategyConcurrencyTest`.)

## B4. Metrics, peek, cleanup

```bash
curl -s "$B/actuator/metrics/booking.reserve?tag=strategy:PESSIMISTIC" | jq '.measurements'
curl -s $B/admin/stats | jq    # bookings, doubleBookedSeats, optimisticConflicts, peakActiveConnections

PGPASSWORD=ticketing psql -h localhost -p 5433 -U ticketing ticketing_bench \
  -c "select id,user_id,seat_id,status,expires_at from bookings order by id"
docker compose exec redis redis-cli -n 1 --scan --pattern 'seat:hold:*'    # benchmark uses Redis db 1

curl -s -XPOST $B/admin/cleanup | jq    # removes bench bookings, BENCH seats, @bench.com users, holds
```

Full load test: `bench/run.sh` (needs native k6; cleans up on exit).

## Notes

- `/admin/*` and `?strategy=` only exist with profile `benchmark`.
- `/admin/reset` wipes all bookings and holds in the benchmark DB; seats go back to AVAILABLE.
- Stop: Ctrl+C the app; `docker compose down` (add `-v` to wipe the DB volume).
