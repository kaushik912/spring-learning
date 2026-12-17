package com.example.dashboard;

final class Models {

    record User(String id, String name) {}

    record Plan(String code) {}

    record Usage(String dataUsed) {
        static Usage unknown() {
            return new Usage("unknown");
        }
    }

    record Offers(String offer) {}

    record Dashboard(User user, Plan plan, Usage usage, Offers offers) {}

    private Models() {}
}
