package com.kaushik.ticketing.event;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "seats")
@Getter
@NoArgsConstructor
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "row_label")
    private String rowLabel;

    @Column(name = "seat_no")
    private int seatNo;

    private BigDecimal price;

    @Enumerated(EnumType.STRING)
    private SeatStatus status;

    @Version
    private long version;

    public boolean isAvailable() {
        return status == SeatStatus.AVAILABLE;
    }

    public void markBooked() {
        this.status = SeatStatus.BOOKED;
    }

    public void markHeld() {
        this.status = SeatStatus.HELD;
    }
}
