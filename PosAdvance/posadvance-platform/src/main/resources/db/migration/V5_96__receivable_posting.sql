-- FIN-07/ACC-05: ghi sổ phải thu 131 cho bán ghi nợ và trả nợ từng phần.
-- Additive: nghĩa vụ cũ mặc định PAID (thu tiền ngay) như hành vi hiện tại.
ALTER TABLE accounting_schema.posting_obligations
    ADD COLUMN IF NOT EXISTS settlement_type VARCHAR(20) NOT NULL DEFAULT 'PAID',
    ADD COLUMN IF NOT EXISTS customer_id VARCHAR(255);
ALTER TABLE accounting_schema.posting_obligations
    ADD CONSTRAINT ck_posting_obligations_settlement_type
    CHECK (settlement_type IN ('PAID', 'RECEIVABLE', 'REPAYMENT')) NOT VALID;

-- Tài khoản phải thu trong mapping phiên bản; null = mặc định giới hạn 131.
ALTER TABLE accounting_schema.posting_account_mappings
    ADD COLUMN IF NOT EXISTS receivable_account_code VARCHAR(50);
