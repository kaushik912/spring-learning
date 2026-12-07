#!/usr/bin/env bash
# Creates the isolated benchmark database (idempotent). Run once before starting the app with the benchmark profile.
# Flyway builds the schema + seed on first app start.
set -euo pipefail
CONTAINER="${PG_CONTAINER:-ticketing-postgres-1}"
if docker exec "$CONTAINER" psql -U ticketing -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='ticketing_bench'" | grep -q 1; then
  echo "ticketing_bench already exists"
else
  docker exec "$CONTAINER" psql -U ticketing -d postgres -c "CREATE DATABASE ticketing_bench OWNER ticketing"
fi
