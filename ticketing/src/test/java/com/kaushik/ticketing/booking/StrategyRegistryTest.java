package com.kaushik.ticketing.booking;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class StrategyRegistryTest {

    @Test
    void overrideIgnoredOutsideBenchmarkProfile() {
        var registry = registry(new MockEnvironment());
        assertThat(registry.resolve(StrategyType.OPTIMISTIC)).isEqualTo(StrategyType.PESSIMISTIC);
        assertThat(registry.resolve(null)).isEqualTo(StrategyType.PESSIMISTIC);
    }

    @Test
    void overrideAndSwitchHonouredUnderBenchmarkProfile() {
        var env = new MockEnvironment();
        env.setActiveProfiles("benchmark");
        var registry = registry(env);
        assertThat(registry.resolve(StrategyType.OPTIMISTIC)).isEqualTo(StrategyType.OPTIMISTIC);
        registry.set(StrategyType.REDIS_HOLD);
        assertThat(registry.resolve(null)).isEqualTo(StrategyType.REDIS_HOLD);
    }

    private static StrategyRegistry registry(MockEnvironment env) {
        return new StrategyRegistry(null, null, null, null, env, StrategyType.PESSIMISTIC);
    }
}
