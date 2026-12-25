CREATE TABLE users (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name     VARCHAR(120) NOT NULL,
    email         VARCHAR(180) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMP(6) NOT NULL,
    updated_at    TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE wallets (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT NULL,
    wallet_code  VARCHAR(40)    NOT NULL,
    currency     VARCHAR(3)     NOT NULL,
    account_type VARCHAR(20)    NOT NULL,
    balance      DECIMAL(19, 4) NOT NULL,
    status       VARCHAR(20)    NOT NULL,
    version      BIGINT         NOT NULL DEFAULT 0,
    created_at   TIMESTAMP(6)   NOT NULL,
    updated_at   TIMESTAMP(6)   NOT NULL,
    CONSTRAINT uk_wallets_code UNIQUE (wallet_code),
    CONSTRAINT uk_wallets_user UNIQUE (user_id),
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE wallet_transactions (
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    reference_id          VARCHAR(36)    NOT NULL,
    type                  VARCHAR(20)    NOT NULL,
    status                VARCHAR(20)    NOT NULL,
    amount                DECIMAL(19, 4) NOT NULL,
    currency              VARCHAR(3)     NOT NULL,
    source_wallet_id      BIGINT         NOT NULL,
    destination_wallet_id BIGINT         NOT NULL,
    description           VARCHAR(255)   NULL,
    initiated_by_user_id  BIGINT         NULL,
    created_at            TIMESTAMP(6)   NOT NULL,
    CONSTRAINT uk_wallet_tx_reference UNIQUE (reference_id),
    CONSTRAINT fk_wallet_tx_source FOREIGN KEY (source_wallet_id) REFERENCES wallets (id),
    CONSTRAINT fk_wallet_tx_destination FOREIGN KEY (destination_wallet_id) REFERENCES wallets (id),
    CONSTRAINT fk_wallet_tx_user FOREIGN KEY (initiated_by_user_id) REFERENCES users (id),
    CONSTRAINT chk_wallet_tx_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_wallet_tx_source ON wallet_transactions (source_wallet_id, created_at);
CREATE INDEX idx_wallet_tx_destination ON wallet_transactions (destination_wallet_id, created_at);

CREATE TABLE ledger_entries (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    transaction_id BIGINT         NOT NULL,
    wallet_id      BIGINT         NOT NULL,
    direction      VARCHAR(10)    NOT NULL,
    amount         DECIMAL(19, 4) NOT NULL,
    balance_after  DECIMAL(19, 4) NOT NULL,
    created_at     TIMESTAMP(6)   NOT NULL,
    CONSTRAINT fk_ledger_tx FOREIGN KEY (transaction_id) REFERENCES wallet_transactions (id),
    CONSTRAINT fk_ledger_wallet FOREIGN KEY (wallet_id) REFERENCES wallets (id),
    CONSTRAINT chk_ledger_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_ledger_wallet ON ledger_entries (wallet_id, created_at);
CREATE INDEX idx_ledger_tx ON ledger_entries (transaction_id);
