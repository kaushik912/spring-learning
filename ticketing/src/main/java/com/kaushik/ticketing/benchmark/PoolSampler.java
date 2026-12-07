package com.kaushik.ticketing.benchmark;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

/** Tracks peak active Hikari connections between resets (benchmark profile only). */
@Component
@Profile("benchmark")
public class PoolSampler {

    private final HikariDataSource hikari;
    private final AtomicInteger peak = new AtomicInteger();

    public PoolSampler(DataSource dataSource) throws SQLException {
        this.hikari = dataSource.unwrap(HikariDataSource.class);
    }

    @Scheduled(fixedRate = 20)
    void sample() {
        var mx = hikari.getHikariPoolMXBean();
        if (mx != null) {
            peak.accumulateAndGet(mx.getActiveConnections(), Math::max);
        }
    }

    void reset() {
        peak.set(0);
    }

    int peakActive() {
        return peak.get();
    }

    int max() {
        return hikari.getMaximumPoolSize();
    }
}
