package com.kaushik.ticketing.booking;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Delegates to the resolved strategy and records {@code booking.reserve} timers tagged by strategy + outcome. */
@Service
@RequiredArgsConstructor
public class BookingService {

    private final StrategyRegistry registry;
    private final MeterRegistry meters;

    public Booking reserve(long seatId, long userId, StrategyType override) {
        var type = registry.resolve(override);
        var sample = Timer.start(meters);
        String outcome = "error";
        try {
            var booking = registry.get(type).reserve(seatId, userId);
            outcome = "success";
            return booking;
        } catch (SeatUnavailableException e) {
            outcome = "conflict";
            throw e;
        } finally {
            sample.stop(Timer.builder("booking.reserve")
                    .tag("strategy", type.name())
                    .tag("outcome", outcome)
                    .publishPercentiles(0.5, 0.95, 0.99)
                    .register(meters));
        }
    }
}
