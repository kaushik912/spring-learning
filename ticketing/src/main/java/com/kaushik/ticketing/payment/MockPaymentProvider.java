package com.kaushik.ticketing.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Fake gateway: approves unless a random draw falls under {@code ticketing.payment.mock.fail-rate} (0..1). */
@Component
public class MockPaymentProvider implements PaymentProvider {

    private final double failRate;

    public MockPaymentProvider(@Value("${ticketing.payment.mock.fail-rate:0}") double failRate) {
        this.failRate = failRate;
    }

    @Override
    public String charge(long userId, BigDecimal amount) {
        if (failRate > 0 && ThreadLocalRandom.current().nextDouble() < failRate) {
            throw new PaymentDeclinedException("Payment declined for user " + userId);
        }
        return "pay_" + UUID.randomUUID();
    }
}
