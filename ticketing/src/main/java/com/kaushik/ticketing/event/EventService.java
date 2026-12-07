package com.kaushik.ticketing.event;

import com.kaushik.ticketing.common.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventService {

    private final EventRepository events;
    private final SeatRepository seats;

    public List<EventDto> listEvents() {
        return events.findAll().stream().map(EventDto::from).toList();
    }

    public EventDto getEvent(Long id) {
        return events.findById(id).map(EventDto::from)
                .orElseThrow(() -> new NotFoundException("Event " + id + " not found"));
    }

    public List<SeatDto> listSeats(Long eventId) {
        if (!events.existsById(eventId)) {
            throw new NotFoundException("Event " + eventId + " not found");
        }
        return seats.findByEventIdOrderByRowLabelAscSeatNoAsc(eventId).stream().map(SeatDto::from).toList();
    }
}
