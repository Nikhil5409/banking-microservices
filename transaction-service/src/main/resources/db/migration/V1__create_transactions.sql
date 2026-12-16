CREATE TABLE transactions (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    reference           VARCHAR(36)   NOT NULL,
    type                VARCHAR(20)   NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    from_account_number VARCHAR(12),
    to_account_number   VARCHAR(12),
    amount              DECIMAL(19,2) NOT NULL,
    currency            VARCHAR(3)    NOT NULL,
    initiated_by        BIGINT        NOT NULL,
    idempotency_key     VARCHAR(64)   NOT NULL,
    request_hash        VARCHAR(64)   NOT NULL,
    failure_reason      VARCHAR(255),
    version             BIGINT        NOT NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    CONSTRAINT pk_transactions PRIMARY KEY (id),
    CONSTRAINT uk_transactions_reference UNIQUE (reference),
    -- One idempotency key per user: a retried request finds the original transaction.
    CONSTRAINT uk_transactions_idempotency UNIQUE (initiated_by, idempotency_key),
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0)
);

CREATE INDEX ix_transactions_from ON transactions (from_account_number, created_at);
CREATE INDEX ix_transactions_to ON transactions (to_account_number, created_at);
CREATE INDEX ix_transactions_status_updated ON transactions (status, updated_at);
