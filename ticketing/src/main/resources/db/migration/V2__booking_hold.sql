-- RedisHold strategy: a HELD booking carries an expiry; the sweeper cancels it once passed.
ALTER TABLE bookings ADD COLUMN expires_at TIMESTAMPTZ;

CREATE INDEX idx_bookings_held_expiry ON bookings (expires_at) WHERE status = 'HELD';
