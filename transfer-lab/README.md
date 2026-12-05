# transfer-lab

Interview revision: 3 ways to make the same A→B / B→A money transfer concurrency-safe (Spring Boot, JPA, Postgres).

| Strategy | How it works | Trade-off | When to use |
|---|---|---|---|
| **PESSIMISTIC** | `SELECT ... FOR UPDATE` on both rows (lowest id first), check balance, change entities. | Others block while you hold locks; lower throughput, deadlock risk if order is wrong. | High contention on the same rows; correctness over speed. |
| **OPTIMISTIC** | `@Version` read-modify-write; commit fails if the version changed; retry the whole transaction. | Wasted work and retries under contention; retries can be exhausted. | Low contention, long think-time, or locks unwanted. |
| **ATOMIC** | One `UPDATE ... SET balance = balance - :amt WHERE balance >= :amt`; 0 rows = insufficient funds. | Only fits simple rules expressible in one statement; bypasses entity lifecycle. | Simple counters/balances; usually the best default. |

## Interview answers

1. **Why doesn't a transaction alone stop races?** Default isolation (READ COMMITTED) lets two transactions read the same balance and both write. Atomicity ≠ isolation from each other's read-then-write.
2. **Pessimistic vs optimistic vs atomic?** Pessimistic: lock first, then work. Optimistic: work freely, detect conflict at commit via version, retry. Atomic: push check+change into one SQL statement so the DB does it under its own row lock.
3. **Deadlock and lock ordering?** A→B locks 1 then 2; B→A locks 2 then 1; each waits on the other. Always touch rows in a global order (lowest id first) so waits can't form a cycle. Applies to optimistic too, since UPDATE locks are taken at flush (see `OptimisticTransferTx`).
4. **Why can't the `@Transactional` retry live in the same bean?** Spring transactions are proxy-based; a call from inside the bean (self-invocation) skips the proxy, so no new transaction per attempt. Also the version conflict is thrown at commit, outside the method body. Put the transaction in a separate bean and the retry loop around it.
5. **Why is check-then-act the core bug?** "Read balance, if enough then write" has a gap; another thread changes the balance in it, so the check is stale. Fix it by closing the gap: lock (pessimistic), detect (optimistic), or merge into one statement (atomic).

## Run

```bash
docker compose up -d          # Postgres on localhost:5434
./mvnw spring-boot:run        # seeds accounts 1 and 2 with 1000 each

# try each strategy (move 50 from account 1 to 2)
curl -X POST "localhost:8080/transfer?strategy=PESSIMISTIC&from=1&to=2&amount=50"
curl -X POST "localhost:8080/transfer?strategy=OPTIMISTIC&from=1&to=2&amount=50"
curl -X POST "localhost:8080/transfer?strategy=ATOMIC&from=1&to=2&amount=50"

# too much -> HTTP 409 (InsufficientFundsException)
curl -i -X POST "localhost:8080/transfer?strategy=ATOMIC&from=1&to=2&amount=999999"

docker compose down
```

## Tests

`./mvnw test` (needs Docker; Testcontainers starts its own Postgres).
Each strategy: concurrent same-direction, opposite-direction (no deadlock), rollback after debit.
`UnsafeBaselineTest` is the bug demo: it passes when updates are lost.
