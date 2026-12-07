# Phase 5: Ship

Status: in progress. Compose stack verified 2026-11-04 (all healthy; register -> hold -> checkout -> consumer email via containers; UI :3000 200; CORS ok). Remaining: fresh-clone test (needs `down -v`), CI first run, GIF, optional Prometheus.
Done when: fresh clone + `docker-compose up --build` works.

## Checklist
- [x] Multi-stage Dockerfile: Spring Boot API (verified)
- [x] Multi-stage Dockerfile: React (nginx) (verified)
- [x] Full `docker-compose.yml`: app, Postgres, Redis, Kafka (KRaft, HOST 9092 + INTERNAL 29092 listeners), frontend (verified)
- [x] Healthchecks + startup ordering (verified)
- [x] GitHub Actions CI (build + tests) (`.github/workflows/ci.yml`, unverified until pushed)
- [ ] Actuator + Prometheus/Grafana (optional)
- [x] Architecture diagram (mermaid in README)
- [ ] README: overview, run steps (done), GIF demo (user records), benchmark table (exists)
- [ ] Final ADR pass (`DECISIONS.md`)
- [ ] Fresh-clone test on clean machine/dir

## Notes
- Needs Docker: ask user first.
