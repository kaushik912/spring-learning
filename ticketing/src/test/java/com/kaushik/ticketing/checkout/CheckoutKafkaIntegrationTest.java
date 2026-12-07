package com.kaushik.ticketing.checkout;

import com.kaushik.ticketing.messaging.NotificationConsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed",
        "ticketing.booking.default-strategy=REDIS_HOLD",
        "ticketing.hold.sweep-interval=PT1H",
        "ticketing.outbox.poll-interval=PT0.2S",
        "ticketing.kafka.retry.initial-ms=100",
        "ticketing.kafka.retry.max-elapsed-ms=500"})
@AutoConfigureMockMvc
@Testcontainers
class CheckoutKafkaIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7")
            .withExposedPorts(6379)
            .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1));

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.8.0");

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired NotificationConsumer consumer;

    long userId;

    @BeforeEach
    void setUp() {
        jdbc.sql("DELETE FROM outbox").update();
        jdbc.sql("DELETE FROM idempotency_keys").update();
        jdbc.sql("DELETE FROM bookings").update();
        jdbc.sql("UPDATE seats SET status = 'AVAILABLE'").update();
        jdbc.sql("DELETE FROM users").update();
        userId = jdbc.sql("INSERT INTO users (email, password_hash) VALUES ('a@b.c', 'x') RETURNING id")
                .query(Long.class).single();
        consumer.sent().clear();
    }

    private long seat(int offset) {
        return jdbc.sql("SELECT id FROM seats ORDER BY id OFFSET :o LIMIT 1").param("o", offset)
                .query(Long.class).single();
    }

    private long hold(long seatId) throws Exception {
        var body = mvc.perform(post("/bookings").with(asUser()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seatId\":%d}".formatted(seatId)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("HELD"))
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private MockHttpServletRequestBuilder checkout(String key, long bookingId) {
        return post("/checkout").with(asUser()).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookingId\":%d}".formatted(bookingId));
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor asUser() {
        return jwt().jwt(j -> j.subject(String.valueOf(userId)))
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"));
    }

    private void awaitSent(int n) throws InterruptedException {
        for (int i = 0; i < 100 && consumer.sent().size() < n; i++) {
            Thread.sleep(100);
        }
        assertThat(consumer.sent()).hasSize(n);
    }

    @Test
    void paidBookingTriggersNotificationAndReplayIsIdempotent() throws Exception {
        long bookingId = hold(seat(0));

        mvc.perform(checkout("k-1", bookingId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        var first = consumer;
        awaitSent(1);
        assertThat(first.sent().get(0).bookingId()).isEqualTo(bookingId);
        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE published_at IS NOT NULL").query(Long.class).single())
                .isEqualTo(1L);

        // replay: same result, no second charge/event
        mvc.perform(checkout("k-1", bookingId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        Thread.sleep(1000);
        assertThat(consumer.sent()).hasSize(1);

        // same key, different request -> 422
        long other = hold(seat(1));
        mvc.perform(checkout("k-1", other)).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void unpublishedOutboxRowIsDeliveredLater() throws Exception {
        // simulates "committed but app/Kafka was down before send": row sits unpublished until the poller runs
        jdbc.sql("""
                INSERT INTO outbox (topic, msg_key, payload) VALUES ('booking-events', '99',
                '{"bookingId":99,"userId":1,"seatId":1,"eventId":1,"amount":50.00,"paymentRef":"pay_x","occurredAt":"2026-01-01T00:00:00Z"}')
                """).update();
        awaitSent(1);
        assertThat(consumer.sent().get(0).bookingId()).isEqualTo(99L);
    }

    @Test
    void checkoutAfterHoldExpiryIsRejected() throws Exception {
        long bookingId = hold(seat(2));
        jdbc.sql("UPDATE bookings SET expires_at = now() - interval '1 minute' WHERE id = :id")
                .param("id", bookingId).update();

        mvc.perform(checkout("k-expired", bookingId)).andExpect(status().isConflict());
    }

    @Test
    void malformedMessageGoesToDeadLetterTopic() throws Exception {
        var props = new java.util.Properties();
        props.put("bootstrap.servers", kafka.getBootstrapServers());
        props.put("key.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        props.put("value.serializer", "org.apache.kafka.common.serialization.StringSerializer");
        try (var producer = new org.apache.kafka.clients.producer.KafkaProducer<String, String>(props)) {
            producer.send(new org.apache.kafka.clients.producer.ProducerRecord<>("booking-events", "bad", "not-json")).get();
        }

        var cprops = new java.util.Properties();
        cprops.put("bootstrap.servers", kafka.getBootstrapServers());
        cprops.put("group.id", "dlt-check");
        cprops.put("auto.offset.reset", "earliest");
        cprops.put("key.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        cprops.put("value.deserializer", "org.apache.kafka.common.serialization.StringDeserializer");
        try (var c = new org.apache.kafka.clients.consumer.KafkaConsumer<String, String>(cprops)) {
            c.subscribe(java.util.List.of("booking-events.DLT"));
            int found = 0;
            for (int i = 0; i < 30 && found == 0; i++) {
                for (var r : c.poll(java.time.Duration.ofMillis(500))) {
                    if ("not-json".equals(r.value())) found++;
                }
            }
            assertThat(found).isEqualTo(1);
        }
    }
}
