# A short guide to threads and limits

Read it top to bottom. Each step builds on the one before.

## 1. The problem: waiting

Most backend code spends its time **waiting**: for a database, or another service. While a thread waits, it does nothing useful.

## 2. The old answer: a thread pool

Think of a restaurant with 8 waiters. Each serves one table and stands there while the food cooks. Table 9 has to wait.

In Spring this is `ThreadPoolTaskExecutor`. It fills up in a surprising order:

1. Use the **core** threads.
2. When they're busy, put tasks in the **queue**.
3. Only when the queue is full, add threads up to **max**.
4. After that, reject.

So with core 8, queue 100 and max 16, it holds at most 116 tasks. The 117th is rejected.

Boot's default pool has 8 core threads and an **unbounded queue**. Step 3 never happens: tasks pile up, and memory can eventually run out. That's why people were told to configure their own.

("Core threads" are not CPU cores. It's just how many threads the pool normally keeps.)

## 3. The new answer: virtual threads (Java 21+)

Now hire a new, very cheap waiter for every table. While the food cooks, they cost almost nothing.

```yaml
spring:
  threads.virtual.enabled: true
```

You don't choose a thread count any more. Virtual threads help with **waiting**. They don't make calculations faster.

## 4. Using them in this demo

```java
DashboardService(BackendClient client,
                 @Qualifier("applicationTaskExecutor") Executor executor) { ... }

CompletableFuture.supplyAsync(() -> client.user(id), executor);
```

`@Qualifier` means "give me the `Executor` bean with this name". Spring Boot creates it, and with virtual threads on, it starts a new one for each task.

Don't leave out `executor`. Without it, the call runs on `ForkJoinPool.commonPool()`: a few threads shared by the whole JVM.

`@Async` methods use the same executor once you add `@EnableAsync`:

```java
@Async
public void sendWelcomeMail(String to) { ... }
```

## 5. But now nothing holds you back

The small pool was slow, but it also protected the database and other services. With virtual threads, 10,000 requests can mean 10,000 calls at once.

So if something can only take N calls, use a `Semaphore`. It's a box of N permits: take one, make the call, give it back.

```java
private final Semaphore limit = new Semaphore(20);

Usage usage(String id) throws InterruptedException {
    limit.acquire();           // no permit left? wait here
    try {
        return client.usage(id);
    } finally {
        limit.release();       // always give it back
    }
}
```

A semaphore controls **how many run at once**. It does not protect shared data:

| Problem | Use |
|---|---|
| too many at once | `Semaphore` |
| shared data, race condition | `synchronized`, `ReentrantLock` |
| a simple counter | `AtomicInteger` |
| a shared map | `ConcurrentHashMap` |

How big? **calls per second × seconds per call**. 100 requests/s × 0.2 s = 20 calls in progress. Never go above what the other service allows.

There's also a one-line setting:

```yaml
spring.task.execution.simple.concurrency-limit: 100
```

> **When full, the caller waits.** This hung our demo at limit 1, so use it only for tasks that don't start other tasks.

## 6. Watch out: your own executor

If you define your own `Executor` bean, Boot stops creating `applicationTaskExecutor`:

- a plain `@Async` starts using **yours**, on platform threads, even with virtual threads enabled
- this demo **fails at startup**, because it asks for Boot's bean by name

To keep both:

```yaml
spring.task.execution.mode: force
```

and name the one you want: `@Async("applicationTaskExecutor")`.

## 7. When a thread pool is still right

For **CPU-heavy** work, such as generating PDFs or resizing images. Only as many threads can compute as you have CPUs:

```java
var cpuPool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
```

(This one has an unbounded queue too.)

## 8. Handling a burst

100 requests arrive per second, but a downstream service takes only 10 per second. Don't make callers wait: put the work in a **bounded** queue, reply "accepted", and drain it slowly.

```java
private final BlockingQueue<String> queue = new ArrayBlockingQueue<>(300);
private final Semaphore inFlight = new Semaphore(15);

boolean enqueue(String job) {
    return queue.offer(job);             // false = full, reply 429
}

@Scheduled(fixedRate = 100)              // every 100 ms = 10 per second
void dispatch() {
    if (!inFlight.tryAcquire()) return;  // too many unfinished: skip
    String job = queue.poll();
    if (job == null) {
        inFlight.release();
        return;
    }
    Thread.startVirtualThread(() -> {
        try {
            callDownstream(job);
        } finally {
            inFlight.release();
        }
    });
}
```

This needs `@EnableScheduling`, and there are two limits at work:

- **the schedule** limits how many calls *start* per second
- **the semaphore** limits how many are *unfinished*, so a slow downstream slows you down too

A queue only absorbs a **burst**. If the extra traffic never stops, most of it gets rejected. And this queue lives in memory, so a restart loses it. If that matters, use a database table, or Kafka if you already run it.

## Remember

1. Virtual threads for waiting, a pool for computing.
2. Put a limit in front of anything that has a limit.
3. Every queue needs a bound.
