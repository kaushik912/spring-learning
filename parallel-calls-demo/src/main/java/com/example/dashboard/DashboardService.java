package com.example.dashboard;

import com.example.dashboard.Models.Dashboard;
import com.example.dashboard.Models.Offers;
import com.example.dashboard.Models.Plan;
import com.example.dashboard.Models.Usage;
import com.example.dashboard.Models.User;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
class DashboardService {

    private final BackendClient client;
    private final Executor executor; // starts a virtual thread per task

    DashboardService(BackendClient client, @Qualifier("applicationTaskExecutor") Executor executor) {
        this.client = client;
        this.executor = executor;
    }

    /** BEFORE: one call after another. 4 x 200 = ~800 ms. */
    Dashboard sequential(String id) {
        User user = client.user(id);
        Plan plan = client.plan(id);
        Usage usage = client.usage(id);
        Offers offers = client.offers(plan.code());
        return new Dashboard(user, plan, usage, offers);
    }

    /** AFTER: independent calls run together. Longest chain is plan -> offers = ~400 ms. */
    Dashboard parallel(String id) {
        CompletableFuture<User> user = async(() -> client.user(id));
        CompletableFuture<Plan> plan = async(() -> client.plan(id));

        // Optional data: don't let it hold up or fail the page.
        CompletableFuture<Usage> usage = async(() -> client.usage(id))
                .completeOnTimeout(Usage.unknown(), 500, TimeUnit.MILLISECONDS)
                .exceptionally(e -> Usage.unknown());

        // Depends on plan, so it starts only after plan returns.
        CompletableFuture<Offers> offers =
                plan.thenComposeAsync(p -> async(() -> client.offers(p.code())), executor);

        CompletableFuture.allOf(user, plan, usage, offers).join();
        return new Dashboard(user.join(), plan.join(), usage.join(), offers.join());
    }

    private <T> CompletableFuture<T> async(Supplier<T> call) {
        return CompletableFuture.supplyAsync(call, executor);
    }
}
