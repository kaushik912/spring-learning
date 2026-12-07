package com.kaushik.ticketing.booking;

import com.kaushik.ticketing.common.NotFoundException;
import com.kaushik.ticketing.event.SeatRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** {@code @Version} check at commit; a lost race retries, then sees the seat as taken. */
@Component
@RequiredArgsConstructor
public class OptimisticStrategy implements SeatLockStrategy {

    private static final int MAX_ATTEMPTS = 3;

    private final SeatRepository seats;
    private final BookingRepository bookings;
    private final TransactionTemplate tx;
    private final MeterRegistry meters;

    @Override
    public Booking reserve(long seatId, long userId) {
        for (int attempt = 1; ; attempt++) {
            try {
                return tx.execute(status -> {
                    var seat = seats.findById(seatId)
                            .orElseThrow(() -> new NotFoundException("Seat " + seatId + " not found"));
                    if (!seat.isAvailable()) {
                        throw new SeatUnavailableException(seatId);
                    }
                    seat.markBooked();
                    return bookings.save(new Booking(userId, seatId, seat.getEventId()));
                });
            } catch (ObjectOptimisticLockingFailureException e) {
                meters.counter("booking.optimistic.conflicts").increment();
                if (attempt == MAX_ATTEMPTS) {
                    throw new SeatUnavailableException(seatId);
                }
            } catch (DataIntegrityViolationException e) {
                throw new SeatUnavailableException(seatId);
            }
        }
    }
}
