package com.example.dashboard;

import com.example.dashboard.Models.Dashboard;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DashboardController {

    private final DashboardService service;

    DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/sequential/{id}")
    Dashboard sequential(@PathVariable String id) {
        return service.sequential(id);
    }

    @GetMapping("/parallel/{id}")
    Dashboard parallel(@PathVariable String id) {
        return service.parallel(id);
    }
}
