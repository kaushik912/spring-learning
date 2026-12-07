package com.kaushik.ticketing.checkout;

import com.kaushik.ticketing.booking.BookingRepository;
import com.kaushik.ticketing.booking.BookingStatus;
import com.kaushik.ticketing.common.NotFoundException;
import com.kaushik.ticketing.event.SeatRepository;
import com.kaushik.ticketing.messaging.KafkaConfig;
import com.kaushik.ticketing.messaging.Outbox;
import com.kaushik.ticketing.messaging.OrderCompletedEvent;
import com.kaushik.ticketing.payment.PaymentProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Confirms a HELD booking after payment. Whole flow is one transaction: the idempotency row is inserted first
 * (a concurrent duplicate blocks on the PK until we commit, then replays our stored response). A declined payment
 * throws, rolling back the key so the client may retry with the same key.
 */
@Service
@RequiredArgsConstructor
public class CheckoutService {

    public record CheckoutRequest(Long bookingId, Long userId) {}

    public record CheckoutResponse(Long bookingId, BookingStatus status, java.math.BigDecimal amount, String paymentRef) {}

    private final JdbcClient jdbc;
    private final BookingRepository bookings;
    private final SeatRepository seats;
    private final PaymentProvider payments;
    private final Outbox outbox;
    private final ObjectMapper mapper;

    @Transactional
    public CheckoutResponse checkout(String key, CheckoutRequest req) {
        String hash = hash(req);
        int inserted = jdbc.sql("INSERT INTO idempotency_keys (key, request_hash) VALUES (:k, :h) ON CONFLICT DO NOTHING")
                .param("k", key).param("h", hash).update();
        if (inserted == 0) {
            return replay(key, hash);
        }

        var booking = bookings.findById(req.bookingId())
                .orElseThrow(() -> new NotFoundException("Booking " + req.bookingId() + " not found"));
        if (!booking.getUserId().equals(req.userId())) {
            throw new CheckoutException(HttpStatus.FORBIDDEN, "Booking belongs to another user");
        }
        if (booking.getStatus() != BookingStatus.HELD) {
            throw new CheckoutException(HttpStatus.CONFLICT, "Booking is " + booking.getStatus() + ", not HELD");
        }
        if (booking.getExpiresAt() != null && booking.getExpiresAt().isBefore(Instant.now())) {
            throw new CheckoutException(HttpStatus.CONFLICT, "Hold expired");
        }

        var seat = seats.findByIdForUpdate(booking.getSeatId())
                .orElseThrow(() -> new NotFoundException("Seat not found"));
        String paymentRef = payments.charge(req.userId(), seat.getPrice());
        seat.markBooked();
        booking.confirm();

        var response = new CheckoutResponse(booking.getId(), booking.getStatus(), seat.getPrice(), paymentRef);
        jdbc.sql("UPDATE idempotency_keys SET response_json = :r WHERE key = :k")
                .param("r", mapper.writeValueAsString(response)).param("k", key).update();
        outbox.add(KafkaConfig.TOPIC, String.valueOf(booking.getId()),
                new OrderCompletedEvent(booking.getId(), booking.getUserId(), seat.getId(),
                        booking.getEventId(), seat.getPrice(), paymentRef, Instant.now()));
        return response;
    }

    private CheckoutResponse replay(String key, String hash) {
        var row = jdbc.sql("SELECT request_hash, response_json FROM idempotency_keys WHERE key = :k")
                .param("k", key)
                .query((rs, n) -> new String[]{rs.getString(1), rs.getString(2)}).single();
        if (!row[0].equals(hash)) {
            throw new CheckoutException(HttpStatus.UNPROCESSABLE_ENTITY, "Idempotency-Key reused with a different request");
        }
        if (row[1] == null) {
            throw new CheckoutException(HttpStatus.CONFLICT, "Request with this Idempotency-Key is still in progress");
        }
        return mapper.readValue(row[1], CheckoutResponse.class);
    }

    private static String hash(CheckoutRequest req) {
        try {
            var digest = MessageDigest.getInstance("SHA-256")
                    .digest((req.bookingId() + ":" + req.userId()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
