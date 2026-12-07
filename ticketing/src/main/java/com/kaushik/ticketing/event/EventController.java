package com.kaushik.ticketing.event;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/events")
@RequiredArgsConstructor
public class EventController {

    private final EventService service;

    @GetMapping
    public List<EventDto> list() {
        return service.listEvents();
    }

    @GetMapping("/{id}")
    public EventDto get(@PathVariable Long id) {
        return service.getEvent(id);
    }

    @GetMapping("/{id}/seats")
    public List<SeatDto> seats(@PathVariable Long id) {
        return service.listSeats(id);
    }
}
