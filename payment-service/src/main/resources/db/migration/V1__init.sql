CREATE TABLE accounts (
  id         UUID PRIMARY KEY,
  owner_name TEXT NOT NULL,
  currency   CHAR(3) NOT NULL,
  type       TEXT NOT NULL CHECK (type IN ('CUSTOMER','EXTERNAL')),
  balance    BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (type = 'EXTERNAL' OR balance >= 0)
);

CREATE TABLE transactions (
  id          UUID PRIMARY KEY,
  type        TEXT NOT NULL CHECK (type IN ('DEPOSIT','WITHDRAWAL','TRANSFER','REVERSAL')),
  reverses_id UUID REFERENCES transactions(id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_reverses ON transactions (reverses_id) WHERE reverses_id IS NOT NULL;

CREATE TABLE ledger_entries (
  id             BIGSERIAL PRIMARY KEY,
  transaction_id UUID NOT NULL REFERENCES transactions(id),
  account_id     UUID NOT NULL REFERENCES accounts(id),
  direction      TEXT NOT NULL CHECK (direction IN ('DEBIT','CREDIT')),
  amount         BIGINT NOT NULL CHECK (amount > 0),
  balance_after  BIGINT NOT NULL,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_entries_account ON ledger_entries (account_id, id DESC);

CREATE TABLE idempotency_keys (
  client_id       TEXT NOT NULL,
  idem_key        TEXT NOT NULL,
  request_hash    CHAR(64) NOT NULL,
  status          TEXT NOT NULL CHECK (status IN ('IN_PROGRESS','COMPLETED')),
  response_status INT,
  response_body   JSONB,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (client_id, idem_key)
);

-- System counterparty for deposits and withdrawals (may go negative)
INSERT INTO accounts (id, owner_name, currency, type)
VALUES ('00000000-0000-0000-0000-000000000001', 'EXTERNAL', 'USD', 'EXTERNAL');