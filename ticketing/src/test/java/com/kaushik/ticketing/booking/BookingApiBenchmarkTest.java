package com.kaushik.ticketing.booking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@ActiveProfiles("benchmark")
@AutoConfigureMockMvc
@Testcontainers
class BookingApiBenchmarkTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redisContainer = new GenericContainer<>("redis:7")
            .withExposedPorts(6379)
            .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1));

    @Autowired MockMvc mvc;

    @Test
    void everyStrategyBooksOnceThenConflicts() throws Exception {
        for (var type : new String[]{"PESSIMISTIC", "OPTIMISTIC", "REDIS_HOLD"}) {
            long firstSeat = resetAndGetFirstSeat();
            mvc.perform(put("/admin/strategy").param("type", type)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.strategy").value(type));

            mvc.perform(book(firstSeat, 1, null)).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.seatId").value(firstSeat));
            mvc.perform(book(firstSeat, 2, null)).andExpect(status().isConflict());

            mvc.perform(get("/admin/stats"))
                    .andExpect(jsonPath("$.bookings").value(1))
                    .andExpect(jsonPath("$.doubleBookedSeats").value(0));
        }
    }

    @Test
    void strategyParamOverridesActiveUnderBenchmarkProfile() throws Exception {
        long firstSeat = resetAndGetFirstSeat();
        mvc.perform(put("/admin/strategy").param("type", "PESSIMISTIC")).andExpect(status().isOk());
        // REDIS_HOLD override creates a HELD booking; the pessimistic default would create CONFIRMED.
        mvc.perform(book(firstSeat, 1, "REDIS_HOLD")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("HELD"));
    }

    @Test
    void invalidBodyIs400() throws Exception {
        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    private long resetAndGetFirstSeat() throws Exception {
        var body = mvc.perform(post("/admin/reset").param("users", "5").param("seats", "5"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"firstSeatId\":(\\d+).*", "$1"));
    }

    private static org.springframework.test.web.servlet.RequestBuilder book(long seatId, long userId, String strategy) {
        var req = post("/bookings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"seatId\":%d,\"userId\":%d}".formatted(seatId, userId));
        return strategy == null ? req : req.param("strategy", strategy);
    }
}
