-- V3 CREATE LEDGER ENTRIES :
-- Double-entry: every transfer creates two entries that add up to 0.
--   A -> B, 500   =>   (A, -500) and (B, +500)
-- Money leaving an account is negative, money arriving is positive.
-- Balance of an account = SUM(amount) of its entries.
-- Entries are never updated or deleted; mistakes are fixed with reversing entries.

CREATE TABLE ledger_entries (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id   UUID         NOT NULL REFERENCES accounts (id),
    transfer_id  UUID         NOT NULL REFERENCES transfers (id),
    amount       BIGINT       NOT NULL,   -- signed, smallest unit (cents)
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ledger_entries_amount_not_zero CHECK (amount <> 0)
);

-- Keeps "SELECT SUM(amount) FROM ledger_entries WHERE account_id = ?" fast.
CREATE INDEX idx_ledger_entries_account ON ledger_entries (account_id);
