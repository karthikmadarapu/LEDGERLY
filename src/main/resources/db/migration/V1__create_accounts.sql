-- V1: accounts
-- An account is a named bucket of money in one currency.
-- There is deliberately NO balance column: the balance is always
-- the sum of this account's ledger entries.

CREATE TABLE accounts (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL,
    currency    CHAR(3)      NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT accounts_currency_format CHECK (currency ~ '^[A-Z]{3}$')
);
