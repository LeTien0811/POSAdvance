-- Các khóa ngoại kèm Merchant để ngăn gắn tiền hoặc phân bổ sang tenant khác.
CREATE TABLE finance_schema.money_accounts (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    account_type varchar(255) NOT NULL,
    name varchar(255) NOT NULL,
    currency varchar(255) NOT NULL,
    provider varchar(255),
    provider_account_ref varchar(255),
    status varchar(255) NOT NULL,
    balance numeric(19,2) NOT NULL,
    version bigint NOT NULL,
    lock_version bigint NOT NULL,
    CONSTRAINT uq_money_account_scope UNIQUE (merchant_id, id),
    CONSTRAINT uq_money_account_provider UNIQUE (merchant_id, provider, provider_account_ref)
);

CREATE TABLE finance_schema.obligations (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    source_type varchar(255) NOT NULL,
    source_id varchar(255) NOT NULL,
    currency varchar(255) NOT NULL,
    total_amount numeric(19,2) NOT NULL,
    settled_amount numeric(19,2) NOT NULL,
    status varchar(255) NOT NULL,
    lock_version bigint NOT NULL,
    CONSTRAINT uq_obligation_source UNIQUE (merchant_id, source_type, source_id),
    CONSTRAINT uq_obligation_scope UNIQUE (merchant_id, id),
    CONSTRAINT ck_obligation_amount CHECK (settled_amount >= 0 AND total_amount >= settled_amount)
);

CREATE TABLE finance_schema.money_movements (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    account_id uuid NOT NULL,
    direction varchar(255) NOT NULL,
    amount numeric(19,2) NOT NULL CHECK (amount > 0),
    currency varchar(255) NOT NULL,
    source_type varchar(255) NOT NULL,
    source_key varchar(255) NOT NULL,
    reference varchar(255),
    status varchar(255) NOT NULL,
    requested_obligation_id uuid,
    transfer_group_id uuid,
    actor_membership_id varchar(255),
    note varchar(255),
    occurred_at timestamptz NOT NULL,
    CONSTRAINT uq_money_movement_source UNIQUE (merchant_id, source_key),
    CONSTRAINT uq_money_movement_scope UNIQUE (merchant_id, id),
    CONSTRAINT fk_money_movement_account FOREIGN KEY (merchant_id, account_id)
        REFERENCES finance_schema.money_accounts (merchant_id, id),
    CONSTRAINT fk_money_requested_obligation FOREIGN KEY (merchant_id, requested_obligation_id)
        REFERENCES finance_schema.obligations (merchant_id, id)
);
CREATE INDEX idx_money_movement_account_time
    ON finance_schema.money_movements (merchant_id, account_id, occurred_at DESC);

CREATE TABLE finance_schema.settlement_allocations (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    obligation_id uuid NOT NULL,
    movement_id uuid NOT NULL,
    amount numeric(19,2) NOT NULL CHECK (amount > 0),
    CONSTRAINT uq_allocation_pair UNIQUE (obligation_id, movement_id),
    CONSTRAINT fk_settlement_obligation_scope FOREIGN KEY (merchant_id, obligation_id)
        REFERENCES finance_schema.obligations (merchant_id, id),
    CONSTRAINT fk_settlement_movement_scope FOREIGN KEY (merchant_id, movement_id)
        REFERENCES finance_schema.money_movements (merchant_id, id)
);

CREATE TABLE finance_schema.reconcile_items (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    movement_id uuid,
    manual_source_key varchar(255),
    manual_payload_hash varchar(64),
    reason varchar(255) NOT NULL,
    detail varchar(255),
    status varchar(255) NOT NULL,
    excess_amount numeric(19,2),
    CONSTRAINT uq_reconcile_manual_source UNIQUE (merchant_id, manual_source_key),
    CONSTRAINT ck_reconcile_manual_evidence CHECK (
        (manual_source_key IS NULL) = (manual_payload_hash IS NULL)),
    CONSTRAINT fk_reconcile_movement_scope FOREIGN KEY (merchant_id, movement_id)
        REFERENCES finance_schema.money_movements (merchant_id, id)
);
