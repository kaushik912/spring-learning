package com.kaushik.ticketing.event;

import java.time.Instant;

public record EventDto(Long id, String name, String venue, Instant startsAt) {

    static EventDto from(Event e) {
        return new EventDto(e.getId(), e.getName(), e.getVenue(), e.getStartsAt());
    }
}
