CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'USER',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE events (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    venue      VARCHAR(255) NOT NULL,
    starts_at  TIMESTAMPTZ  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE seats (
    id         BIGSERIAL PRIMARY KEY,
    event_id   BIGINT       NOT NULL REFERENCES events (id),
    row_label  VARCHAR(10)  NOT NULL,
    seat_no    INT          NOT NULL,
    price      NUMERIC(10, 2) NOT NULL,
    status     VARCHAR(20)  NOT NULL DEFAULT 'AVAILABLE',
    version    BIGINT       NOT NULL DEFAULT 0,
    UNIQUE (event_id, row_label, seat_no)
);

CREATE INDEX idx_seats_event ON seats (event_id);

CREATE TABLE bookings (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    seat_id    BIGINT      NOT NULL REFERENCES seats (id),
    event_id   BIGINT      NOT NULL REFERENCES events (id),
    status     VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- DB-level guarantee: one active booking per seat. Safety net under every lock strategy.
CREATE UNIQUE INDEX uq_booking_active_seat ON bookings (seat_id) WHERE status <> 'CANCELLED';
