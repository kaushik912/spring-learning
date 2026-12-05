# Postgres cheat sheet (transfer-lab)

Run from the `transfer-lab/` folder with the compose Postgres up (`docker compose up -d`) and the app started once (schema is `create-drop`, so tables exist only while the app runs).

## Connect

```bash
# interactive psql inside the container
docker compose exec postgres psql -U transferlab -d transferlab

# one-off query, no interactive shell
docker compose exec postgres psql -U transferlab -d transferlab -c "select * from account order by id;"
```

(Port 5434 is also exposed, so `psql -h localhost -p 5434 -U transferlab transferlab` works if psql is installed locally. Password: `transferlab`.)

## Check balances

```sql
select id, owner_name, balance, version from account order by id;

-- money conservation check: must stay 2000.00
select sum(balance) as total from account;

-- anything negative? must return 0 rows
select * from account where balance < 0;
```

`version` increments on each OPTIMISTIC commit, so it also shows how many updates hit a row.

## Reset balances between experiments

```sql
update account set balance = 1000, version = 0 where id in (1, 2);
```

## Schema inspection (psql meta-commands)

```text
\dt                 list tables
\d account          columns, types, constraints, indexes
\d+ account         same plus storage and comments
\l                  list databases
\conninfo           who/where am I connected as
\x                  toggle expanded (vertical) output
\timing             show query time
\q                  quit
```

Same via SQL:

```sql
select column_name, data_type, is_nullable
from information_schema.columns
where table_name = 'account'
order by ordinal_position;
```

## Watch locks and transactions (useful for PESSIMISTIC and deadlocks)

```sql
-- who is running / waiting right now
select pid, state, wait_event_type, wait_event, left(query, 80) as query
from pg_stat_activity
where datname = 'transferlab' and pid <> pg_backend_pid();

-- who blocks whom
select pid, pg_blocking_pids(pid) as blocked_by, left(query, 60) as query
from pg_stat_activity
where cardinality(pg_blocking_pids(pid)) > 0;

-- row locks held (needs: create extension pgrowlocks;)
select * from pgrowlocks('account');
```

## Try a lock by hand (two terminals)

```sql
-- terminal 1
begin;
select * from account where id = 1 for update;   -- keep open

-- terminal 2
begin;
select * from account where id = 1 for update;   -- blocks until terminal 1 commits/rolls back

-- terminal 1
commit;                                          -- terminal 2 proceeds
```

Deadlock by hand: T1 locks id 1 then id 2, T2 locks id 2 then id 1. Postgres aborts one with `deadlock detected` after `deadlock_timeout` (1s).

## Useful settings

```sql
show transaction_isolation;   -- read committed (the default; why check-then-act races)
show deadlock_timeout;
```

## Stop / wipe

```bash
docker compose down        # stop (data lives only in the container)
docker compose down -v     # also remove volumes
```
