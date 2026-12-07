package com.kaushik.ticketing.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fake notification service: "sends" the ticket email by logging. Separate consumer group, can be split out later. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "ticketing.notifications.enabled", matchIfMissing = true)
public class NotificationConsumer {

    private final ObjectMapper mapper;

    /** Processed events, kept for tests/inspection. */
    private final List<OrderCompletedEvent> sent = new CopyOnWriteArrayList<>();

    @KafkaListener(topics = KafkaConfig.TOPIC)
    public void onOrderCompleted(String payload) {
        var e = mapper.readValue(payload, OrderCompletedEvent.class);
        log.info("EMAIL to user {}: ticket for seat {} (event {}), booking {}, paid {} [{}]",
                e.userId(), e.seatId(), e.eventId(), e.bookingId(), e.amount(), e.paymentRef());
        sent.add(e);
    }

    public List<OrderCompletedEvent> sent() {
        return sent;
    }
}
