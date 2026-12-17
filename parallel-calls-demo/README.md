# Parallel downstream calls (CompletableFuture + virtual threads)

A dashboard needs data from four slow services. Same data, two ways of fetching it.

```
sequential:  user ─► plan ─► usage ─► offers          ~850 ms

parallel:    user  ────┐
             plan  ────┼─► offers ─┐                   ~430 ms
             usage ────┘           └─► response
```

`offers` needs the plan code, so `plan → offers` stays sequential and sets the total.

## Run

Java 21+. No Docker.

```bash
./mvnw spring-boot:run
```

In another terminal:

```bash
curl -w '  %{time_total}s\n' localhost:8088/sequential/1      # ~0.85s
curl -w '  %{time_total}s\n' localhost:8088/parallel/1        # ~0.43s

# usage service takes 1.5s for id "slow"
curl -w '  %{time_total}s\n' localhost:8088/sequential/slow   # ~2.1s, waits for it
curl -w '  %{time_total}s\n' localhost:8088/parallel/slow     # ~0.5s, usage = "unknown"
```

The first request is slower (warm-up). Tests: `./mvnw test`.

## Read in this order

| File | What to look at |
|---|---|
| `DashboardService` | `sequential()` vs `parallel()`, the whole idea |
| `BackendClient` | ordinary blocking code; logs the thread it runs on |
| `application.yml` | virtual threads on, HTTP timeouts |
| `FakeBackendController` | the four slow "services", in the same app for simplicity |

## The tools used

| Code | Why |
|---|---|
| `supplyAsync(call, executor)` | start a call without waiting |
| `thenComposeAsync` | start `offers` once `plan` is back |
| `completeOnTimeout` | give up on optional data after 500 ms |
| `exceptionally` | optional data failed: use a default |
| `allOf(...).join()` | wait for everything |

## Concept gotchas

**What is `@Qualifier("applicationTaskExecutor") Executor executor`?**
"Inject the `Executor` bean with this name." Spring Boot creates it; `spring.threads.virtual.enabled` decides the kind:

| Setting | Bean |
|---|---|
| `true` | `SimpleAsyncTaskExecutor`: new virtual thread per task |
| `false` | `ThreadPoolTaskExecutor`: pooled platform threads |

Pass it to `supplyAsync(call, executor)`. Without it, the call runs on `ForkJoinPool.commonPool()`: few threads, shared JVM-wide, bad for blocking HTTP.

Plain-Java equivalent of the virtual-thread executor:

```java
Executor executor = Executors.newVirtualThreadPerTaskExecutor();
```

## Try it

1. Set `spring.threads.virtual.enabled: false` and compare thread names in the log.
2. Delete `completeOnTimeout` and call `/parallel/slow`.
3. Make `offers` not depend on `plan`. What is the new total?

## Interview points

- `completeOnTimeout` stops **waiting**, not the HTTP call. The read timeout ends the call.
- If `user` or `plan` fails, the request fails, but the other calls still run to completion.
- One request now hits downstream services in parallel. Protect them with limits.
- Virtual threads make waiting cheap; they don't make any call faster.
