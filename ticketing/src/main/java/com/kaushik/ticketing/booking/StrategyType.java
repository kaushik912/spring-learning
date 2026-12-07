package com.kaushik.ticketing.booking;

public enum StrategyType {
    NO_LOCK,
    PESSIMISTIC,
    OPTIMISTIC,
    REDIS_HOLD
}
