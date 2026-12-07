package com.kaushik.ticketing.booking;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/** Cancels HELD bookings past {@code expires_at}, frees their seats, and drops any leftover Redis keys. */
@Component
@RequiredArgsConstructor
public class HoldSweeper {

    private static final String SWEEP_SQL = """
            WITH expired AS (
                UPDATE bookings SET status = 'CANCELLED'
                WHERE status = 'HELD' AND expires_at < now()
                RETURNING seat_id)
            UPDATE seats SET status = 'AVAILABLE', version = version + 1
            WHERE id IN (SELECT seat_id FROM expired)
            RETURNING id""";

    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;

    @Scheduled(fixedDelayString = "${ticketing.hold.sweep-interval:PT30S}")
    public int sweep() {
        List<Long> freed = jdbc.sql(SWEEP_SQL).query(Long.class).list();
        freed.forEach(seatId -> redis.delete(RedisHoldStrategy.holdKey(seatId)));
        return freed.size();
    }
}
