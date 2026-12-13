CREATE TABLE accounts (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    account_number VARCHAR(12)   NOT NULL,
    owner_id       BIGINT        NOT NULL,
    owner_username VARCHAR(30)   NOT NULL,
    type           VARCHAR(20)   NOT NULL,
    balance        DECIMAL(19,2) NOT NULL,
    currency       VARCHAR(3)    NOT NULL,
    status         VARCHAR(20)   NOT NULL,
    version        BIGINT        NOT NULL,
    created_at     DATETIME(6)   NOT NULL,
    updated_at     DATETIME(6)   NOT NULL,
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT uk_accounts_number UNIQUE (account_number),
    CONSTRAINT ck_accounts_balance_non_negative CHECK (balance >= 0)
);

CREATE INDEX ix_accounts_owner ON accounts (owner_id);

CREATE TABLE ledger_entries (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    account_id    BIGINT        NOT NULL,
    reference     VARCHAR(64)   NOT NULL,
    type          VARCHAR(10)   NOT NULL,
    amount        DECIMAL(19,2) NOT NULL,
    balance_after DECIMAL(19,2) NOT NULL,
    created_at    DATETIME(6)   NOT NULL,
    CONSTRAINT pk_ledger_entries PRIMARY KEY (id),
    CONSTRAINT uk_ledger_reference UNIQUE (reference),
    CONSTRAINT fk_ledger_account FOREIGN KEY (account_id) REFERENCES accounts (id)
);

CREATE INDEX ix_ledger_account ON ledger_entries (account_id);
