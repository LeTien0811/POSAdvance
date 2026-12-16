-- DEC-ACC-02 (bổ sung V5_78): giữ ngày ghi nhận gốc và phiên bản chính sách
-- để retry dựng lại đúng giao dịch lịch sử, không dùng ngày chạy retry.
-- Additive, không sửa dữ liệu hiện có.
ALTER TABLE accounting_schema.posting_obligations
    ADD COLUMN IF NOT EXISTS recognition_date date,
    ADD COLUMN IF NOT EXISTS policy_version varchar(100);

-- POSTED bắt buộc tham chiếu bút toán thật; không cho POSTED thiếu journal.
-- NOT VALID để không chặn migration trên dữ liệu cũ, vẫn áp cho ghi mới.
ALTER TABLE accounting_schema.posting_obligations
    ADD CONSTRAINT ck_posting_obligations_posted_journal
    CHECK (status <> 'POSTED' OR journal_id IS NOT NULL) NOT VALID;
