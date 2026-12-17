# Concept gotchas

## Two rules to remember

**1. Turn virtual threads on.**

```yaml
spring.threads.virtual.enabled: true
```

**2. If something downstream can only take N calls, put a `Semaphore(N)` around that call.**

```java
private final Semaphore limit = new Semaphore(20);

Usage usage(String id) throws InterruptedException {
    limit.acquire();
    try {
        return client.usage(id);
    } finally {
        limit.release();   // always give the permit back
    }
}
```

In short: **virtual threads make waiting cheap, and a semaphore protects whatever you're waiting on.**

## What is `@Qualifier("applicationTaskExecutor") Executor executor`?

"Inject the `Executor` bean with this name." Spring Boot creates it, and with virtual threads on, it starts a new virtual thread per task.

Pass it to `supplyAsync(call, executor)`. Without it, the call runs on `ForkJoinPool.commonPool()`: few threads, shared JVM-wide, bad for blocking HTTP.

Plain-Java equivalent:

```java
Executor executor = Executors.newVirtualThreadPerTaskExecutor();
```
