### High contention (100 users race for 1 seat, 20 rounds)

| Strategy | Winners (expected) | Double-booked | Failed | p50 ms | p95 ms | p99 ms | req/s | OCC conflicts | Peak DB conns |
|---|---|---|---|---|---|---|---|---|---|
| PESSIMISTIC | 20 (20) | 0 | 0 | 121.8 | 210.9 | 268.0 | 169 | 0 | 10/10 |
| OPTIMISTIC | 20 (20) | 0 | 0 | 69.6 | 134.8 | 157.6 | 172 | 0 | 10/10 |
| REDIS_HOLD | 20 (20) | 0 | 0 | 48.0 | 112.0 | 142.9 | 172 | 0 | 1/10 |

### Low contention (100 users, 1000 seats, disjoint)

| Strategy | Winners (expected) | Double-booked | Failed | p50 ms | p95 ms | p99 ms | req/s | OCC conflicts | Peak DB conns |
|---|---|---|---|---|---|---|---|---|---|
| PESSIMISTIC | 1000 (1000) | 0 | 0 | 112.2 | 208.7 | 224.6 | 795 | 0 | 10/10 |
| OPTIMISTIC | 1000 (1000) | 0 | 0 | 113.3 | 212.0 | 228.4 | 749 | 0 | 10/10 |
| REDIS_HOLD | 1000 (1000) | 0 | 0 | 142.8 | 282.2 | 333.3 | 562 | 0 | 10/10 |
