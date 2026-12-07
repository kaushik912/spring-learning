package com.kaushik.ticketing.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Publishes unpublished outbox rows in id order. {@code FOR UPDATE SKIP LOCKED} lets multiple app instances poll
 * safely. Each send is awaited; any failure rolls back the batch so rows are retried next tick (at-least-once, so
 * consumers must tolerate duplicates).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPoller {

    private record Row(long id, String topic, String key, String payload) {}

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;

    @Scheduled(fixedDelayString = "${ticketing.outbox.poll-interval:PT1S}")
    @Transactional
    public int poll() {
        List<Row> rows = jdbc.sql("""
                        SELECT id, topic, msg_key, payload FROM outbox
                        WHERE published_at IS NULL ORDER BY id LIMIT 100 FOR UPDATE SKIP LOCKED""")
                .query((rs, n) -> new Row(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)))
                .list();
        for (Row r : rows) {
            try {
                kafka.send(r.topic(), r.key(), r.payload()).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (Exception e) {
                log.warn("Outbox publish failed for row {}, will retry: {}", r.id(), e.toString());
                throw new IllegalStateException(e);
            }
            jdbc.sql("UPDATE outbox SET published_at = now() WHERE id = :id").param("id", r.id()).update();
        }
        return rows.size();
    }
}
