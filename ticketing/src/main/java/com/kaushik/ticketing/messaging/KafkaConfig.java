package com.kaushik.ticketing.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

@Configuration
public class KafkaConfig {

    public static final String TOPIC = "booking-events";
    public static final String DLT = TOPIC + ".DLT";

    @Bean
    NewTopic bookingEventsTopic() {
        return TopicBuilder.name(TOPIC).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic bookingEventsDlt() {
        return TopicBuilder.name(DLT).partitions(3).replicas(1).build();
    }

    /** Retries with exponential backoff, then routes the record to {@code booking-events.DLT}. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaOperations<Object, Object> template,
                                          @org.springframework.beans.factory.annotation.Value("${ticketing.kafka.retry.initial-ms:500}") long initialMs,
                                          @org.springframework.beans.factory.annotation.Value("${ticketing.kafka.retry.max-elapsed-ms:5000}") long maxElapsedMs) {
        var backOff = new ExponentialBackOff(initialMs, 2.0);
        backOff.setMaxElapsedTime(maxElapsedMs);
        return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(template,
                (record, ex) -> new org.apache.kafka.common.TopicPartition(DLT, -1)), backOff);
    }
}
