package com.kaushik.ticketing.booking;

import com.kaushik.ticketing.common.NotFoundException;
import com.kaushik.ticketing.event.SeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** {@code SELECT ... FOR UPDATE}: concurrent requests queue on the seat row. */
@Component
@RequiredArgsConstructor
public class PessimisticStrategy implements SeatLockStrategy {

    private final SeatRepository seats;
    private final BookingRepository bookings;
    private final TransactionTemplate tx;

    @Override
    public Booking reserve(long seatId, long userId) {
        try {
            return tx.execute(status -> {
                var seat = seats.findByIdForUpdate(seatId)
                        .orElseThrow(() -> new NotFoundException("Seat " + seatId + " not found"));
                if (!seat.isAvailable()) {
                    throw new SeatUnavailableException(seatId);
                }
                seat.markBooked();
                return bookings.save(new Booking(userId, seatId, seat.getEventId()));
            });
        } catch (DataIntegrityViolationException e) {
            throw new SeatUnavailableException(seatId);
        }
    }
}
