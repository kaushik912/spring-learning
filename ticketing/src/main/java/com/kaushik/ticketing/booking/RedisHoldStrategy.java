package com.kaushik.ticketing.booking;

import com.kaushik.ticketing.common.NotFoundException;
import com.kaushik.ticketing.event.SeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;

/**
 * {@code SET NX EX} wins the hold in Redis (fast, no DB contention for losers); the winner
 * then records a HELD booking with {@code expires_at}. Redis TTL expires the hold; {@link HoldSweeper}
 * cleans up the DB side. If Redis loses a key, the seat status + {@code @Version} check still rejects the second holder.
 */
@Component
public class RedisHoldStrategy implements SeatLockStrategy {

    private final StringRedisTemplate redis;
    private final SeatRepository seats;
    private final BookingRepository bookings;
    private final TransactionTemplate tx;
    private final Duration holdTtl;

    public RedisHoldStrategy(StringRedisTemplate redis, SeatRepository seats, BookingRepository bookings,
                             TransactionTemplate tx, @Value("${ticketing.hold.ttl:PT5M}") Duration holdTtl) {
        this.redis = redis;
        this.seats = seats;
        this.bookings = bookings;
        this.tx = tx;
        this.holdTtl = holdTtl;
    }

    static String holdKey(long seatId) {
        return "seat:hold:" + seatId;
    }

    @Override
    public Booking reserve(long seatId, long userId) {
        String key = holdKey(seatId);
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, String.valueOf(userId), holdTtl))) {
            throw new SeatUnavailableException(seatId);
        }
        try {
            return tx.execute(status -> {
                var seat = seats.findById(seatId)
                        .orElseThrow(() -> new NotFoundException("Seat " + seatId + " not found"));
                if (!seat.isAvailable()) {
                    throw new SeatUnavailableException(seatId);
                }
                seat.markHeld();
                return bookings.save(Booking.held(userId, seatId, seat.getEventId(), Instant.now().plus(holdTtl)));
            });
        } catch (DataIntegrityViolationException | OptimisticLockingFailureException e) {
            redis.delete(key);
            throw new SeatUnavailableException(seatId);
        } catch (RuntimeException e) {
            redis.delete(key);
            throw e;
        }
    }
}
