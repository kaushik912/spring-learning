#!/usr/bin/env python3
"""Turns bench/results/*.json into the README comparison tables (markdown on stdout + results/summary.md)."""
import json
import pathlib

root = pathlib.Path(__file__).parent / "results"
EXPECTED = {"high": 20, "low": 1000}
out = []

for sc, title in (("high", "High contention (100 users race for 1 seat, 20 rounds)"),
                  ("low", "Low contention (100 users, 1000 seats, disjoint)")):
    out += [f"### {title}", "",
            "| Strategy | Winners (expected) | Double-booked | Failed | p50 ms | p95 ms | p99 ms | req/s | OCC conflicts | Peak DB conns |",
            "|---|---|---|---|---|---|---|---|---|---|"]
    for st in ("PESSIMISTIC", "OPTIMISTIC", "REDIS_HOLD"):
        k = root / f"{sc}-{st}.k6.json"
        s = root / f"{sc}-{st}.stats.json"
        if not (k.exists() and s.exists()):
            continue
        m = json.loads(k.read_text())["metrics"]
        stats = json.loads(s.read_text())
        d = m["http_req_duration"]
        c = lambda name: int(m.get(name, {}).get("count", 0))
        out.append(
            f"| {st} | {c('won')} ({EXPECTED[sc]}) | {stats['doubleBookedSeats']} | {c('failed')} "
            f"| {d['med']:.1f} | {d['p(95)']:.1f} | {d['p(99)']:.1f} | {m['http_reqs']['rate']:.0f} "
            f"| {stats['optimisticConflicts']} | {stats['peakActiveConnections']}/{stats['poolMax']} |")
    out.append("")

text = "\n".join(out)
(root / "summary.md").write_text(text)
print(text)
