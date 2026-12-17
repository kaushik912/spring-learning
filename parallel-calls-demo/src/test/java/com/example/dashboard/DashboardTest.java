package com.example.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.dashboard.Models.Dashboard;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = "server.port=8089")
class DashboardTest {

    @Autowired
    DashboardService service;

    @Test
    void parallelIsFasterAndReturnsTheSameData() {
        service.parallel("1"); // warm up

        long sequential = millis(() -> service.sequential("1"));
        long parallel = millis(() -> service.parallel("1"));

        assertEquals(service.sequential("1"), service.parallel("1"));
        assertTrue(sequential >= 800, "sequential took " + sequential);
        assertTrue(parallel < 700, "parallel took " + parallel);
    }

    @Test
    void slowOptionalServiceFallsBack() {
        assertEquals("unknown", service.parallel("slow").usage().dataUsed());
        assertEquals("12 GB", service.sequential("slow").usage().dataUsed()); // waits the full 1.5 s
    }

    private static long millis(Supplier<Dashboard> call) {
        long start = System.nanoTime();
        call.get();
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }
}
