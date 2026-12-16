-- BCR-02 (Owner 17/12/2026): phân bổ trả nợ THỦ CÔNG theo từng khoản nợ gốc.
-- Không FIFO/mặc định: mỗi REPAYMENT phải có allocation tường minh tới
-- CHARGE entry của đúng Merchant+khách, tổng allocation = số tiền thu.
-- Additive, không sửa dữ liệu cũ.
ALTER TABLE finance_schema.customer_debt_entries
    ADD COLUMN IF NOT EXISTS money_account_id UUID;

CREATE TABLE IF NOT EXISTS finance_schema.customer_debt_allocations (
    id UUID PRIMARY KEY,
    merchant_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    repayment_entry_id UUID NOT NULL
        REFERENCES finance_schema.customer_debt_entries(id),
    charge_entry_id UUID NOT NULL
        REFERENCES finance_schema.customer_debt_entries(id),
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'VND',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (repayment_entry_id, charge_entry_id)
);
CREATE INDEX IF NOT EXISTS idx_debt_alloc_charge
    ON finance_schema.customer_debt_allocations(charge_entry_id);
CREATE INDEX IF NOT EXISTS idx_debt_alloc_merchant_customer
    ON finance_schema.customer_debt_allocations(merchant_id, customer_id);
