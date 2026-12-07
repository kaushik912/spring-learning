package com.kaushik.ticketing.payment;

import java.math.BigDecimal;

public interface PaymentProvider {

    /** Charges the user; throws {@link PaymentDeclinedException} if declined. Returns a payment reference. */
    String charge(long userId, BigDecimal amount);
}
