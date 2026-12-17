# Spring Learning

Umbrella repo of small, self-contained Spring / Spring Boot projects. Each folder isolates one concept or failure mode, with its own build. Start with the folder's README where there is one.

## Concurrency and data correctness

| Project | What it shows |
|---|---|
| [ticketing](ticketing/) | Seat booking with 4 swappable lock strategies, k6 benchmarks, JWT, idempotent checkout, outbox to Kafka, React UI |
| [booking-system](booking-system/) | Movie seat booking using a conditional `UPDATE` |
| [transfer-lab](transfer-lab/) | Money transfer made safe three ways, with interview Q&A |
| [idempotency-key-race-demo](idempotency-key-race-demo/) | Check-then-act idempotency race that double-charges |
| [singleton-scope-bug-demo](singleton-scope-bug-demo/) | Shared singleton field race |
| [parallel-calls-demo](parallel-calls-demo/) | Sequential vs parallel downstream calls with `CompletableFuture` and virtual threads |

## Kafka and messaging

| Project | What it shows |
|---|---|
| [scheduled-email](scheduled-email/) | One scheduled job on many instances must email each user exactly once; four variants |
| [duplicate-delivery-demo](duplicate-delivery-demo/) | Kafka redelivery causing double processing |
| [consumer-lag-demo](consumer-lag-demo/) | Consumer lag growing while consumers look healthy |
| [payment-volume-streaming-demo](payment-volume-streaming-demo/) | Kafka Streams rolling 24h payment total |

## Sagas and tracing

| Project | What it shows |
|---|---|
| [saga-orchestrator-tracing-demo](saga-orchestrator-tracing-demo/) | Orchestrated saga over Kafka with one Jaeger trace, including compensation |
| [saga-choreography-tracing-demo](saga-choreography-tracing-demo/) | The same saga, choreographed |
| [saga-transfer-demo](saga-transfer-demo/) | Transfer: buggy version and saga fix |
| [request-latency-tracing-demo](request-latency-tracing-demo/) | Finding the slow step in a request with tracing |

## Resource exhaustion

| Project | What it shows |
|---|---|
| [io-exhaustion-demo](io-exhaustion-demo/) | Thread pool exhausted by a blocking call |
| [db-io-exhaustion-demo](db-io-exhaustion-demo/) | Connection pool exhausted by an index-defeating query |
| [resource-exhaustion-demo](resource-exhaustion-demo/) | CPU and memory "healthy but wrong" bugs |

## Microservices and APIs

| Project | What it shows |
|---|---|
| [learning-microservices](learning-microservices/) | Learning notes on a Spring Boot microservices architecture |
| [product-catalog-api](product-catalog-api/) | Product catalog REST API with Redis cache |

## Prompt templates for new projects
- [`learning_template.md`](learning_template.md): "create a project and explain this topic"
- [`issue_template.md`](issue_template.md): "reproduce this issue with an intentional bug, then write `bug-fix-notes-<topic>.md`"
