package com.kaushik.ticketing.booking;

public class SeatUnavailableException extends RuntimeException {

    public SeatUnavailableException(long seatId) {
        super("Seat " + seatId + " is not available");
    }
}
