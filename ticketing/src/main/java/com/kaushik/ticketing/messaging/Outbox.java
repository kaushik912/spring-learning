package com.kaushik.ticketing.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Writes events to the outbox table inside the caller's transaction (so commit = event recorded atomically). */
@Component
@RequiredArgsConstructor
public class Outbox {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, String key, Object event) {
        jdbc.sql("INSERT INTO outbox (topic, msg_key, payload) VALUES (:t, :k, :p)")
                .param("t", topic).param("k", key).param("p", mapper.writeValueAsString(event)).update();
    }
}
