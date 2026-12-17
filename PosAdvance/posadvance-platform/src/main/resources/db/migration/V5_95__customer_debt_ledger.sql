-- FIN-07: sổ nợ khách hàng (ghi sổ nợ), bút toán bất biến, số dư = CHARGE - REPAYMENT.
CREATE TABLE IF NOT EXISTS finance_schema.customer_debt_entries (
    id UUID PRIMARY KEY,
    merchant_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    order_id UUID,
    entry_type VARCHAR(20) NOT NULL CHECK (entry_type IN ('CHARGE','REPAYMENT')),
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    idempotency_key VARCHAR(200) NOT NULL,
    actor_membership_id UUID,
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (merchant_id, idempotency_key)
);
CREATE INDEX IF NOT EXISTS idx_debt_merchant_customer ON finance_schema.customer_debt_entries(merchant_id, customer_id, created_at);
