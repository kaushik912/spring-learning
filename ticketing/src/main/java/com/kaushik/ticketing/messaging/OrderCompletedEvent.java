package com.kaushik.ticketing.messaging;

import java.math.BigDecimal;
import java.time.Instant;

public record OrderCompletedEvent(long bookingId, long userId, long seatId, long eventId,
                                  BigDecimal amount, String paymentRef, Instant occurredAt) {
}
