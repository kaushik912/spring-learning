package com.kaushik.ticketing.event;

import java.math.BigDecimal;

public record SeatDto(Long id, String rowLabel, int seatNo, BigDecimal price, SeatStatus status) {

    static SeatDto from(Seat s) {
        return new SeatDto(s.getId(), s.getRowLabel(), s.getSeatNo(), s.getPrice(), s.getStatus());
    }
}
