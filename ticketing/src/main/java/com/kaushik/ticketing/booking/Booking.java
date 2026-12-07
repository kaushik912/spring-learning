package com.kaushik.ticketing.booking;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "bookings")
@Getter
@NoArgsConstructor
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "seat_id")
    private Long seatId;

    @Column(name = "event_id")
    private Long eventId;

    @Enumerated(EnumType.STRING)
    private BookingStatus status = BookingStatus.CONFIRMED;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    public Booking(long userId, long seatId, long eventId) {
        this.userId = userId;
        this.seatId = seatId;
        this.eventId = eventId;
    }

    public void confirm() {
        this.status = BookingStatus.CONFIRMED;
        this.expiresAt = null;
    }

    public static Booking held(long userId, long seatId, long eventId, Instant expiresAt) {
        var booking = new Booking(userId, seatId, eventId);
        booking.status = BookingStatus.HELD;
        booking.expiresAt = expiresAt;
        return booking;
    }
}
