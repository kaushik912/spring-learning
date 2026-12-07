-- Checkout idempotency: one row per client-supplied key. response_json is set once processing commits.
CREATE TABLE idempotency_keys (
    key           VARCHAR(100) PRIMARY KEY,
    request_hash  VARCHAR(64)  NOT NULL,
    response_json TEXT,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
