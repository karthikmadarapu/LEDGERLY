-- V2 CREATE TRANSFERS :
-- from_acc -> to_acc
-- A transfer is the EVENT a user asked for ("A paid B 500").
-- The ledger entries (next migration) are the accounting for that event.

CREATE TABLE transfers (
    id               UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    from_account_id  UUID         NOT NULL REFERENCES accounts (id),
    to_account_id    UUID         NOT NULL REFERENCES accounts (id),
    amount           BIGINT       NOT NULL,   -- smallest unit (cents)
    currency         CHAR(3)      NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT transfers_amount_positive   CHECK (amount > 0),
    CONSTRAINT transfers_different_accounts CHECK (from_account_id <> to_account_id),
    CONSTRAINT transfers_currency_format   CHECK (currency ~ '^[A-Z]{3}$')
);

-- Postgres does not index foreign keys automatically.
-- These make "show me all transfers for account X" fast.
CREATE INDEX idx_transfers_from_account ON transfers (from_account_id);
CREATE INDEX idx_transfers_to_account   ON transfers (to_account_id);
