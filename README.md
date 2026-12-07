# Spring Learning

Umbrella repo of small, self-contained Spring / Spring Boot projects. Each folder isolates one concept or failure mode, with its own `pom.xml`. Start with the folder's README where there is one.

## Concurrency & data correctness
- [`ticketing/`](ticketing/) — concert seat booking: 4 swappable seat-lock strategies (none / pessimistic / optimistic / Redis hold) benchmarked with k6, JWT auth, idempotent checkout, transactional outbox → Kafka, React UI, Docker Compose.
- [`booking-system/`](booking-system/) — movie seat booking using a conditional `UPDATE` for concurrency.
- [`transfer-lab/`](transfer-lab/) — A→B / B→A money transfer made safe three ways (pessimistic lock, optimistic `@Version` + retry, atomic conditional `UPDATE`), with interview Q&A.
- [`idempotency-key-race-demo/`](idempotency-key-race-demo/) — check-then-act idempotency race that double-charges.
- [`singleton-scope-bug-demo/`](singleton-scope-bug-demo/) — shared singleton field race.

## Kafka & messaging
- [`scheduled-email/`](scheduled-email/) — one `@Scheduled` job on many instances must email 1000 users exactly once. Four variants: simple JDBC, simple JPA, outbox / `SKIP LOCKED`, Kafka (consumer group + DLT).
- [`duplicate-delivery-demo/`](duplicate-delivery-demo/) — Kafka redelivery causing double processing.
- [`consumer-lag-demo/`](consumer-lag-demo/) — consumer lag growing while consumers look healthy.
- [`payment-volume-streaming-demo/`](payment-volume-streaming-demo/) — Kafka Streams rolling 24h payment total (USD/EUR/GBP).

## Sagas & tracing
- [`saga-orchestrator-tracing-demo/`](saga-orchestrator-tracing-demo/) — orchestrated saga over Kafka (order / inventory / payment), one end-to-end Jaeger trace via the OTel Java agent, incl. compensation.
- [`saga-choreography-tracing-demo/`](saga-choreography-tracing-demo/) — the same idea, choreographed, multi-module.
- [`saga-transfer-demo/`](saga-transfer-demo/) — transfer: buggy version vs saga fix.
- [`request-latency-tracing-demo/`](request-latency-tracing-demo/) — tracing request latency with a local observability stack.

## Resource exhaustion
- [`io-exhaustion-demo/`](io-exhaustion-demo/) — thread pool exhausted by a blocking call.
- [`db-io-exhaustion-demo/`](db-io-exhaustion-demo/) — DB connection pool exhausted by an index-defeating query.
- [`resource-exhaustion-demo/`](resource-exhaustion-demo/) — CPU / memory "healthy but wrong" bugs.

## Microservices & APIs
- [`learning-microservices/`](learning-microservices/) — microservices architecture, based on `reference_repos/fully-completed-microservices-Java-Springboot`.
- [`product-catalog-api/`](product-catalog-api/) — product catalog REST API (Bruno / curl).

## Prompt templates for new projects
- [`learning_template.md`](learning_template.md) — "create a project and explain this topic".
- [`issue_template.md`](issue_template.md) — "reproduce this issue with an intentional bug, then write `bug-fix-notes-<topic>.md`".
