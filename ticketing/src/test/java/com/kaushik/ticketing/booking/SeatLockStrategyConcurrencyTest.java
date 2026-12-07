package com.kaushik.ticketing.booking;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Testcontainers
class SeatLockStrategyConcurrencyTest {

    private static final int THREADS = 100;
    private static final long SEAT_ID = 1;

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redisContainer = new GenericContainer<>("redis:7")
            .withExposedPorts(6379)
            .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1));

    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired NoLockStrategy noLock;
    @Autowired PessimisticStrategy pessimistic;
    @Autowired OptimisticStrategy optimistic;
    @Autowired RedisHoldStrategy redisHold;
    @Autowired HoldSweeper sweeper;

    @BeforeEach
    void reset() {
        redis.delete(RedisHoldStrategy.holdKey(SEAT_ID));
        jdbc.update("DELETE FROM bookings");
        jdbc.update("UPDATE seats SET status = 'AVAILABLE', version = 0");
        jdbc.update("""
                INSERT INTO users (id, email, password_hash)
                SELECT i, 'u' || i || '@test.com', 'x' FROM generate_series(1, ?) i
                ON CONFLICT DO NOTHING""", THREADS);
    }

    @Test
    void noLockDoubleBooks() throws Exception {
        // The DB unique index would mask the race; drop it to show what NoLock really does.
        jdbc.execute("DROP INDEX uq_booking_active_seat");
        try {
            int winners = race(noLock);
            assertThat(winners).isGreaterThan(1);
            assertThat(bookingRows()).isGreaterThan(1);
        } finally {
            jdbc.execute("DELETE FROM bookings");
            jdbc.execute("CREATE UNIQUE INDEX uq_booking_active_seat ON bookings (seat_id) WHERE status <> 'CANCELLED'");
        }
    }

    @Test
    void pessimisticHasExactlyOneWinner() throws Exception {
        assertThat(race(pessimistic)).isEqualTo(1);
        assertThat(bookingRows()).isEqualTo(1);
    }

    @Test
    void optimisticHasExactlyOneWinner() throws Exception {
        assertThat(race(optimistic)).isEqualTo(1);
        assertThat(bookingRows()).isEqualTo(1);
    }

    @Test
    void redisHoldHasExactlyOneWinner() throws Exception {
        assertThat(race(redisHold)).isEqualTo(1);
        assertThat(bookingRows()).isEqualTo(1);
        assertThat(redis.getExpire(RedisHoldStrategy.holdKey(SEAT_ID))).isBetween(1L, 300L);
    }

    @Test
    void sweeperReleasesExpiredHoldAndSeatCanBeReserved() {
        redisHold.reserve(SEAT_ID, 1);
        assertThatThrownBy(() -> redisHold.reserve(SEAT_ID, 2)).isInstanceOf(SeatUnavailableException.class);
        assertThat(sweeper.sweep()).isZero(); // not expired yet

        jdbc.update("UPDATE bookings SET expires_at = now() - interval '1 second' WHERE seat_id = ?", SEAT_ID);
        assertThat(sweeper.sweep()).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT status FROM seats WHERE id = ?", String.class, SEAT_ID))
                .isEqualTo("AVAILABLE");
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE seat_id = ?", String.class, SEAT_ID))
                .isEqualTo("CANCELLED");
        assertThat(redisHold.reserve(SEAT_ID, 2).getUserId()).isEqualTo(2);
    }

    private int bookingRows() {
        return jdbc.queryForObject("SELECT count(*) FROM bookings WHERE seat_id = ?", Integer.class, SEAT_ID);
    }

    /** Fires THREADS simultaneous reserves on one seat; returns successes. Losers must fail with SeatUnavailable. */
    private int race(SeatLockStrategy strategy) throws Exception {
        var pool = Executors.newFixedThreadPool(THREADS);
        var startGate = new CountDownLatch(1);
        var winners = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int u = 1; u <= THREADS; u++) {
            long userId = u;
            futures.add(pool.submit(() -> {
                startGate.await();
                try {
                    strategy.reserve(SEAT_ID, userId);
                    winners.incrementAndGet();
                } catch (SeatUnavailableException expected) {
                    // lost the race
                }
                return null;
            }));
        }
        startGate.countDown();
        for (Future<?> f : futures) {
            f.get(); // surfaces any unexpected exception
        }
        pool.shutdown();
        return winners.get();
    }
}
