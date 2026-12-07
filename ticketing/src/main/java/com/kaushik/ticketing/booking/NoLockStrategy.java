package com.kaushik.ticketing.booking;

import com.kaushik.ticketing.common.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Deliberately broken: check-then-act with no transaction, lock or version check.
 * Exists to demonstrate double-booking; the sleep widens the race window.
 */
@Component
@RequiredArgsConstructor
public class NoLockStrategy implements SeatLockStrategy {

    private static final long RACE_WINDOW_MS = 20;

    private final JdbcClient jdbc;

    @Override
    public Booking reserve(long seatId, long userId) {
        var seat = jdbc.sql("SELECT event_id, status FROM seats WHERE id = ?")
                .param(seatId)
                .query((rs, i) -> new Object[]{rs.getLong("event_id"), rs.getString("status")})
                .optional()
                .orElseThrow(() -> new NotFoundException("Seat " + seatId + " not found"));
        if (!"AVAILABLE".equals(seat[1])) {
            throw new SeatUnavailableException(seatId);
        }
        sleep();
        long eventId = (Long) seat[0];
        jdbc.sql("UPDATE seats SET status = 'BOOKED' WHERE id = ?").param(seatId).update();
        jdbc.sql("INSERT INTO bookings (user_id, seat_id, event_id) VALUES (?, ?, ?)")
                .params(userId, seatId, eventId).update();
        return new Booking(userId, seatId, eventId);
    }

    private static void sleep() {
        try {
            Thread.sleep(RACE_WINDOW_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
