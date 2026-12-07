package com.kaushik.ticketing.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed",
        "ticketing.booking.default-strategy=REDIS_HOLD",
        "ticketing.ratelimit.holds-per-minute=3",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "ticketing.outbox.poll-interval=PT1H"})
@AutoConfigureMockMvc
@Testcontainers
class AuthSecurityTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7")
            .withExposedPorts(6379)
            .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1));

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    private String register(String email) throws Exception {
        var body = mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password123\"}".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return body.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");
    }

    @Test
    void protectedEndpointsRequireToken() throws Exception {
        mvc.perform(get("/events")).andExpect(status().isOk());
        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("{\"seatId\":1}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/bookings").header("Authorization", "Bearer garbage")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seatId\":1}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registerLoginAndDuplicate() throws Exception {
        register("dup@x.com");
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@x.com\",\"password\":\"password123\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@x.com\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("USER"));
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@x.com\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userCannotUseAdminButAdminCan() throws Exception {
        String userToken = register("user@x.com");
        mvc.perform(put("/admin/strategy").param("type", "NO_LOCK").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        register("admin@x.com");
        jdbc.sql("UPDATE users SET role = 'ADMIN' WHERE email = 'admin@x.com'").update();
        var login = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@x.com\",\"password\":\"password123\"}"))
                .andReturn().getResponse().getContentAsString();
        String adminToken = login.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");
        // authorised (no /admin controller outside benchmark profile -> 404, not 403)
        mvc.perform(put("/admin/strategy").param("type", "NO_LOCK").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void holdEndpointIsRateLimitedPerUser() throws Exception {
        String token = register("rate@x.com");
        long firstSeat = jdbc.sql("SELECT min(id) FROM seats").query(Long.class).single();
        int tooMany = 0;
        for (int i = 0; i < 5; i++) {
            var res = mvc.perform(post("/bookings").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"seatId\":%d}".formatted(firstSeat + i))).andReturn().getResponse();
            if (res.getStatus() == 429) {
                tooMany++;
            }
        }
        assertThat(tooMany).isEqualTo(2);
    }
}
