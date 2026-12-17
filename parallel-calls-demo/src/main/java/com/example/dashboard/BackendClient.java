package com.example.dashboard;

import com.example.dashboard.Models.Offers;
import com.example.dashboard.Models.Plan;
import com.example.dashboard.Models.Usage;
import com.example.dashboard.Models.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Plain blocking HTTP calls. Nothing async here. */
@Component
class BackendClient {

    private static final Logger log = LoggerFactory.getLogger(BackendClient.class);

    private final RestClient http;

    BackendClient(RestClient.Builder builder, @Value("${backend.url}") String url) {
        this.http = builder.baseUrl(url).build();
    }

    User user(String id) {
        return get("/users/{id}", User.class, id);
    }

    Plan plan(String id) {
        return get("/plans/{id}", Plan.class, id);
    }

    Usage usage(String id) {
        return get("/usage/{id}", Usage.class, id);
    }

    Offers offers(String planCode) {
        return get("/offers/{code}", Offers.class, planCode);
    }

    private <T> T get(String uri, Class<T> type, String arg) {
        log.info("GET {} [{}] on {}", uri, arg, Thread.currentThread());
        return http.get().uri(uri, arg).retrieve().body(type);
    }
}
