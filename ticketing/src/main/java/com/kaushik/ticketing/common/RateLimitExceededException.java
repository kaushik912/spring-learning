package com.kaushik.ticketing.common;

public class RateLimitExceededException extends RuntimeException {
    public RateLimitExceededException() {
        super("Too many seat-hold requests, slow down");
    }
}
