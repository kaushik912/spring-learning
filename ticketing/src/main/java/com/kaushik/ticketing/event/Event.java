package com.kaushik.ticketing.event;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "events")
@Getter
@NoArgsConstructor
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String venue;

    @Column(name = "starts_at")
    private Instant startsAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;
}
