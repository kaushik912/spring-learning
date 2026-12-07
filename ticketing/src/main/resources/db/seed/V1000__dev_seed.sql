INSERT INTO events (name, venue, starts_at) VALUES
    ('Coldplay Live', 'Wembley Stadium', now() + interval '60 days'),
    ('Hamilton', 'Victoria Palace Theatre', now() + interval '30 days');

INSERT INTO seats (event_id, row_label, seat_no, price)
SELECT e.id, r.row_label, s.seat_no, 50.00
FROM events e
CROSS JOIN (VALUES ('A'), ('B'), ('C')) AS r (row_label)
CROSS JOIN generate_series(1, 10) AS s (seat_no);
