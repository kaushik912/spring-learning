package com.example.dashboard;

import com.example.dashboard.Models.Offers;
import com.example.dashboard.Models.Plan;
import com.example.dashboard.Models.Usage;
import com.example.dashboard.Models.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Stands in for four remote services. Each takes 200 ms. */
@RestController
class FakeBackendController {

    @GetMapping("/users/{id}")
    User user(@PathVariable String id) {
        pause(200);
        return new User(id, "Asha");
    }

    @GetMapping("/plans/{id}")
    Plan plan(@PathVariable String id) {
        pause(200);
        return new Plan("GOLD");
    }

    /** id "slow" makes this service take 1.5 s. */
    @GetMapping("/usage/{id}")
    Usage usage(@PathVariable String id) {
        pause(id.equals("slow") ? 1500 : 200);
        return new Usage("12 GB");
    }

    @GetMapping("/offers/{planCode}")
    Offers offers(@PathVariable String planCode) {
        pause(200);
        return new Offers("Free roaming for " + planCode);
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
