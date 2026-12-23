-- V4 CREATE IDEMPOTENCY KEYS :
-- A client sends the same key when it retries the same request.
-- The PRIMARY KEY makes a second insert with the same key fail,
-- even if both requests arrive at the same moment.
-- request_hash detects a key reused with a different request body.
-- transfer_id is NOT NULL: the key is saved in the same transaction as the transfer.

CREATE TABLE idempotency_keys (
    idempotency_key  TEXT         PRIMARY KEY,
    request_hash     TEXT         NOT NULL,
    transfer_id      UUID         NOT NULL REFERENCES transfers (id),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
