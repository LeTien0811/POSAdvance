-- DEC-ACC-02 (bổ sung V5_78/V5_79): snapshot bất biến của giao dịch gốc
-- trong nghĩa vụ ghi sổ, để retry dựng lại đúng bút toán ban đầu thay vì
-- đọc lại Order hiện tại (đơn có thể đã trả hàng/điều chỉnh sau đó).
-- Additive, nullable cho nghĩa vụ cũ; không sửa dữ liệu hiện có.
ALTER TABLE accounting_schema.posting_obligations
    ADD COLUMN IF NOT EXISTS total_amount numeric,
    ADD COLUMN IF NOT EXISTS vat_amount   numeric,
    ADD COLUMN IF NOT EXISTS cash_payment boolean,
    ADD COLUMN IF NOT EXISTS actor_id     varchar(255);
