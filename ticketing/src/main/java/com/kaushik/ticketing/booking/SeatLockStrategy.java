package com.kaushik.ticketing.booking;

public interface SeatLockStrategy {

    /** Reserves the seat for the user, or throws {@link SeatUnavailableException} if already taken. */
    Booking reserve(long seatId, long userId);
}
