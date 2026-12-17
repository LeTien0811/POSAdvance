-- BCR-03 Returns Posting: tài khoản giảm trừ doanh thu + clearing hoàn tiền
-- trong mapping versioned (không hardcode 521/5111 theo chế độ kế toán).
-- Null = chưa cấu hình; ghi sổ trả hàng FAILED rõ lý do, không đoán.
ALTER TABLE accounting_schema.posting_account_mappings
    ADD COLUMN IF NOT EXISTS sales_returns_account_code VARCHAR(50),
    ADD COLUMN IF NOT EXISTS refund_clearing_account_code VARCHAR(50);

-- Nghĩa vụ tách sự kiện: RETURN_RECOGNITION (duyệt) / RETURN_SETTLEMENT (chi thật).
ALTER TABLE accounting_schema.posting_obligations
    DROP CONSTRAINT IF EXISTS ck_posting_obligations_settlement_type;
ALTER TABLE accounting_schema.posting_obligations
    ADD CONSTRAINT ck_posting_obligations_settlement_type
    CHECK (settlement_type IN ('PAID','RECEIVABLE','REPAYMENT','RETURN_RECOGNITION','RETURN_SETTLEMENT')) NOT VALID;
