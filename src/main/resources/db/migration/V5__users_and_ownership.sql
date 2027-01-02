-- V5: users, account ownership, and per-user idempotency keys.

-- 1. Remove week 1/2 test data. It has no owner and can't satisfy the new rules.
--    (Decided: everything in the database so far is test data.)
DELETE FROM idempotency_keys;
DELETE FROM ledger_entries;
DELETE FROM transfers;
DELETE FROM accounts;

-- 2. Who can log in.
CREATE TABLE users (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    username       VARCHAR(50)  NOT NULL,
    password_hash  VARCHAR(100) NOT NULL,   -- bcrypt hash, never the real password
    role           VARCHAR(20)  NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT users_username_unique    UNIQUE (username),
    CONSTRAINT users_username_lowercase CHECK (username = lower(username)),
    CONSTRAINT users_role_valid         CHECK (role IN ('CUSTOMER', 'ADMIN'))
);

-- 3. Every account belongs to exactly one user.
ALTER TABLE accounts ADD COLUMN owner_id UUID NOT NULL REFERENCES users (id);
CREATE INDEX idx_accounts_owner ON accounts (owner_id);

-- 4. Idempotency keys belong to a user: my "abc123" and yours are different keys.
ALTER TABLE idempotency_keys ADD COLUMN user_id UUID NOT NULL REFERENCES users (id);
ALTER TABLE idempotency_keys DROP CONSTRAINT idempotency_keys_pkey;
ALTER TABLE idempotency_keys ADD PRIMARY KEY (user_id, idempotency_key);
