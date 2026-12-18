# Manual test flow (through Phase 5)

Copy-paste top to bottom. Needs `curl` and `jq`. Seeded data (profile `dev`): events 1-2, seats 1-60 (event 1 = seats 1-30).

Covers JWT auth, hold -> pay -> Kafka email, idempotency, rate limit, RBAC. Races are covered by `SeatLockStrategyConcurrencyTest`.

Fastest way to try the UI instead: `docker compose up --build`, open http://localhost:3000.

---

## A0. Start

Short hold TTL + fast sweeper so the expiry demo (A6) takes seconds:

```bash
cd ~/github_projs/portfolio-scratchpad/ticketing
docker compose up -d postgres redis kafka        # Postgres :5433, Redis :6380, Kafka :9092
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
# promote to ADMIN in the DB, log in again -> allowed (404 here: no /admin controller exists)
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

## Stop

Ctrl+C the app; `docker compose down` (add `-v` to wipe the DB volume).
