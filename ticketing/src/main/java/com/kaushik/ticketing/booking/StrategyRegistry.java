package com.kaushik.ticketing.booking;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds the active {@link SeatLockStrategy}. Runtime switching and the per-request override are
 * honoured only under the {@code benchmark} profile; otherwise the configured default is always used.
 * Switch only while idle: Redis holds and DB locks are unaware of each other.
 */
@Component
public class StrategyRegistry {

    private final Map<StrategyType, SeatLockStrategy> strategies = new EnumMap<>(StrategyType.class);
    private final AtomicReference<StrategyType> active;
    private final boolean benchmark;

    public StrategyRegistry(NoLockStrategy noLock, PessimisticStrategy pessimistic, OptimisticStrategy optimistic,
                            RedisHoldStrategy redisHold, Environment env,
                            @Value("${ticketing.booking.default-strategy:PESSIMISTIC}") StrategyType defaultStrategy) {
        strategies.put(StrategyType.NO_LOCK, noLock);
        strategies.put(StrategyType.PESSIMISTIC, pessimistic);
        strategies.put(StrategyType.OPTIMISTIC, optimistic);
        strategies.put(StrategyType.REDIS_HOLD, redisHold);
        this.active = new AtomicReference<>(defaultStrategy);
        this.benchmark = env.acceptsProfiles(Profiles.of("benchmark"));
    }

    public StrategyType current() {
        return active.get();
    }

    public void set(StrategyType type) {
        active.set(type);
    }

    /** The strategy for a request: the override if allowed (benchmark profile only), else the active one. */
    public StrategyType resolve(StrategyType override) {
        return benchmark && override != null ? override : active.get();
    }

    public SeatLockStrategy get(StrategyType type) {
        return strategies.get(type);
    }
}
