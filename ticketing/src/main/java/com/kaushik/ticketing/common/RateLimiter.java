package com.kaushik.ticketing.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Fixed-window Redis counter (INCR + EXPIRE). {@code limit <= 0} disables. */
@Component
public class RateLimiter {

    private final StringRedisTemplate redis;
    private final int holdsPerMinute;

    public RateLimiter(StringRedisTemplate redis, @Value("${ticketing.ratelimit.holds-per-minute:10}") int holdsPerMinute) {
        this.redis = redis;
        this.holdsPerMinute = holdsPerMinute;
    }

    public void checkHold(long userId) {
        if (holdsPerMinute <= 0) {
            return;
        }
        String key = "ratelimit:hold:" + userId + ":" + System.currentTimeMillis() / 60_000;
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1) {
            redis.expire(key, Duration.ofMinutes(2));
        }
        if (count != null && count > holdsPerMinute) {
            throw new RateLimitExceededException();
        }
    }
}
