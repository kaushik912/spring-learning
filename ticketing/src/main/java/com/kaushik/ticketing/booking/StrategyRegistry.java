package com.kaushik.ticketing.booking;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 * Maps {@link StrategyType} to its {@link SeatLockStrategy}. The active one is fixed at startup by
 * {@code ticketing.booking.default-strategy}.
 */
@Component
public class StrategyRegistry {

    private final Map<StrategyType, SeatLockStrategy> strategies = new EnumMap<>(StrategyType.class);
    private final StrategyType active;

    public StrategyRegistry(NoLockStrategy noLock, PessimisticStrategy pessimistic, OptimisticStrategy optimistic,
                            RedisHoldStrategy redisHold,
                            @Value("${ticketing.booking.default-strategy:PESSIMISTIC}") StrategyType defaultStrategy) {
        strategies.put(StrategyType.NO_LOCK, noLock);
        strategies.put(StrategyType.PESSIMISTIC, pessimistic);
        strategies.put(StrategyType.OPTIMISTIC, optimistic);
        strategies.put(StrategyType.REDIS_HOLD, redisHold);
        this.active = defaultStrategy;
    }

    public StrategyType current() {
        return active;
    }

    public SeatLockStrategy get(StrategyType type) {
        return strategies.get(type);
    }
}
