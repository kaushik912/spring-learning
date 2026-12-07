package com.kaushik.ticketing.benchmark;

import com.kaushik.ticketing.booking.StrategyRegistry;
import com.kaushik.ticketing.booking.StrategyType;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Benchmark-only admin endpoints: strategy switching, state reset, result stats. */
@RestController
@RequestMapping("/admin")
@Profile("benchmark")
@RequiredArgsConstructor
public class BenchmarkController {

    private static final String BENCH_ROW = "BENCH";

    private final StrategyRegistry registry;
    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;
    private final MeterRegistry meters;
    private final PoolSampler pool;

    @GetMapping("/strategy")
    public Map<String, Object> strategy() {
        return Map.of("strategy", registry.current());
    }

    /** Switch only while idle. */
    @PutMapping("/strategy")
    public Map<String, Object> setStrategy(@RequestParam StrategyType type) {
        registry.set(type);
        return strategy();
    }

    /**
     * Clean slate: drops bookings and Redis holds, frees all seats, ensures users 1..users exist and
     * (re)creates {@code seats} benchmark seats on event 1. Returns the first benchmark seat id.
     */
    @PostMapping("/reset")
    @Transactional
    public Map<String, Object> reset(@RequestParam(defaultValue = "100") int users,
                                     @RequestParam(defaultValue = "1000") int seats) {
        var keys = redis.keys("seat:hold:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
        jdbc.sql("DELETE FROM bookings").update();
        jdbc.sql("DELETE FROM seats WHERE row_label = ?").param(BENCH_ROW).update();
        jdbc.sql("UPDATE seats SET status = 'AVAILABLE', version = 0").update();
        jdbc.sql("""
                INSERT INTO users (id, email, password_hash)
                SELECT i, 'u' || i || '@bench.com', 'x' FROM generate_series(1, ?) i
                ON CONFLICT DO NOTHING""").param(users).update();
        // explicit ids bypass the sequence; resync so later registrations don't collide
        jdbc.sql("SELECT setval('users_id_seq', (SELECT max(id) FROM users))").query().singleValue();
        jdbc.sql("""
                INSERT INTO seats (event_id, row_label, seat_no, price)
                SELECT (SELECT min(id) FROM events), ?, i, 50.00 FROM generate_series(1, ?) i""")
                .params(BENCH_ROW, seats).update();
        long firstSeatId = jdbc.sql("SELECT min(id) FROM seats WHERE row_label = ?")
                .param(BENCH_ROW).query(Long.class).single();
        meters.getMeters().stream()
                .filter(m -> m.getId().getName().startsWith("booking."))
                .forEach(meters::remove);
        pool.reset();
        return Map.of("firstSeatId", firstSeatId, "seats", seats, "users", users);
    }

    /** Removes everything {@link #reset} created: BENCH seats, their bookings, bench users, Redis holds. */
    @PostMapping("/cleanup")
    @Transactional
    public Map<String, Object> cleanup() {
        var keys = redis.keys("seat:hold:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
        int bookings = jdbc.sql("DELETE FROM bookings").update();
        int seats = jdbc.sql("DELETE FROM seats WHERE row_label = ?").param(BENCH_ROW).update();
        jdbc.sql("UPDATE seats SET status = 'AVAILABLE', version = 0").update();
        int users = jdbc.sql("DELETE FROM users WHERE email LIKE '%@bench.com'").update();
        return Map.of("bookings", bookings, "benchSeats", seats, "benchUsers", users);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        long bookings = jdbc.sql("SELECT count(*) FROM bookings WHERE status <> 'CANCELLED'")
                .query(Long.class).single();
        long distinctSeats = jdbc.sql("SELECT count(DISTINCT seat_id) FROM bookings WHERE status <> 'CANCELLED'")
                .query(Long.class).single();
        var conflicts = meters.find("booking.optimistic.conflicts").counter();
        return Map.of(
                "strategy", registry.current(),
                "bookings", bookings,
                "doubleBookedSeats", bookings - distinctSeats,
                "optimisticConflicts", conflicts == null ? 0 : (long) conflicts.count(),
                "peakActiveConnections", pool.peakActive(),
                "poolMax", pool.max());
    }
}
