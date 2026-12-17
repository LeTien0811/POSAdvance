-- BCR-03 completion: VAT lũy kế + quyết toán giảm nợ + COGS sự kiện thực nhận.
ALTER TABLE order_schema.return_cases
    ADD COLUMN IF NOT EXISTS approved_vat_amount NUMERIC(19,4) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS debt_adjusted_amount NUMERIC(19,4) NOT NULL DEFAULT 0;

ALTER TABLE accounting_schema.posting_obligations
    DROP CONSTRAINT IF EXISTS ck_posting_obligations_settlement_type;
ALTER TABLE accounting_schema.posting_obligations
    ADD CONSTRAINT ck_posting_obligations_settlement_type
    CHECK (settlement_type IN ('PAID','RECEIVABLE','REPAYMENT','RETURN_RECOGNITION',
        'RETURN_SETTLEMENT','RETURN_COGS_REVERSAL','RETURN_DEBT_SETTLEMENT')) NOT VALID;

-- Sổ nợ: RETURN_ADJUSTMENT giảm số dư như REPAYMENT nhưng không qua MoneyAccount.
ALTER TABLE finance_schema.customer_debt_entries
    DROP CONSTRAINT IF EXISTS customer_debt_entries_entry_type_check;
ALTER TABLE finance_schema.customer_debt_entries
    ADD CONSTRAINT customer_debt_entries_entry_type_check
    CHECK (entry_type IN ('CHARGE','REPAYMENT','RETURN_ADJUSTMENT')) NOT VALID;
