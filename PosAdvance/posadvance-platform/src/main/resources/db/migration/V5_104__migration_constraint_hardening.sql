-- GRADUATION-FINAL-01: vá constraint/độ dài cột phát hiện khi audit
-- chuỗi migration V5_75..V5_103 trên candidate HEAD 480315b.
-- Additive/forward-only, không sửa migration đã có. Renumber nếu batch
-- song song đã chiếm V5_104 trước khi push (kiểm tra HEAD thật).

-- 1) P0: RETURN_DEBT_SETTLEMENT dài 22 ký tự nhưng settlement_type là
--    VARCHAR(20) từ V5_96 -> INSERT nghĩa vụ giảm nợ trả hàng (BCR-03,
--    V5_101) sẽ lỗi "value too long". Nới cột trước khi code chạy.
ALTER TABLE accounting_schema.posting_obligations
    ALTER COLUMN settlement_type TYPE VARCHAR(32);

-- 2) merchant_id của mapping VARCHAR(50) (V5_90) hẹp hơn quy ước
--    varchar(255) của posting_obligations/ID hệ thống; mã tài khoản
--    COGS/tồn kho VARCHAR(32) (V5_91) hẹp hơn các mã còn lại VARCHAR(50).
ALTER TABLE accounting_schema.posting_account_mappings
    ALTER COLUMN merchant_id TYPE VARCHAR(255),
    ALTER COLUMN cogs_account_code TYPE VARCHAR(50),
    ALTER COLUMN inventory_account_code TYPE VARCHAR(50);

-- 3) Validate các CHECK còn NOT VALID từ V5_79/V5_101: dữ liệu cũ phải
--    thỏa cùng quy tắc với ghi mới. Nếu VALIDATE lỗi, dừng migration để
--    đối soát dữ liệu vi phạm, không âm thầm bỏ qua.
ALTER TABLE accounting_schema.posting_obligations
    VALIDATE CONSTRAINT ck_posting_obligations_posted_journal;
ALTER TABLE accounting_schema.posting_obligations
    VALIDATE CONSTRAINT ck_posting_obligations_settlement_type;
ALTER TABLE finance_schema.customer_debt_entries
    VALIDATE CONSTRAINT customer_debt_entries_entry_type_check;

-- 4) CHECK còn thiếu, thêm NOT VALID (áp cho ghi mới/cập nhật, không chặn
--    migration vì dữ liệu cũ; validate sau khi đối soát dữ liệu thật).
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_posting_obligations_amounts_nonnegative') THEN
        ALTER TABLE accounting_schema.posting_obligations
            ADD CONSTRAINT ck_posting_obligations_amounts_nonnegative
            CHECK (retry_count >= 0
               AND (total_amount IS NULL OR total_amount >= 0)
               AND (vat_amount IS NULL OR vat_amount >= 0)
               AND (cogs_amount IS NULL OR cogs_amount >= 0)) NOT VALID;
    END IF;

    -- Cặp tài khoản phải khai cùng nhau (service đã validate; DB chưa).
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_posting_mapping_cogs_pair') THEN
        ALTER TABLE accounting_schema.posting_account_mappings
            ADD CONSTRAINT ck_posting_mapping_cogs_pair
            CHECK ((cogs_account_code IS NULL) = (inventory_account_code IS NULL)) NOT VALID;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_posting_mapping_returns_pair') THEN
        ALTER TABLE accounting_schema.posting_account_mappings
            ADD CONSTRAINT ck_posting_mapping_returns_pair
            CHECK ((sales_returns_account_code IS NULL) = (refund_clearing_account_code IS NULL)) NOT VALID;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_return_cases_approved_amounts_nonnegative') THEN
        ALTER TABLE order_schema.return_cases
            ADD CONSTRAINT ck_return_cases_approved_amounts_nonnegative
            CHECK (approved_vat_amount >= 0 AND debt_adjusted_amount >= 0) NOT VALID;
    END IF;

    -- Hoàn chuyển khoản thủ công bắt buộc quỹ + mã giao dịch bằng chứng.
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_return_cases_refund_method') THEN
        ALTER TABLE order_schema.return_cases
            ADD CONSTRAINT ck_return_cases_refund_method
            CHECK (refund_method IS NULL
                OR refund_method IN ('CASH', 'MANUAL_BANK_TRANSFER')) NOT VALID;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_return_cases_manual_refund_evidence') THEN
        ALTER TABLE order_schema.return_cases
            ADD CONSTRAINT ck_return_cases_manual_refund_evidence
            CHECK (refund_method IS DISTINCT FROM 'MANUAL_BANK_TRANSFER'
                OR (refund_money_account_id IS NOT NULL
                    AND refund_external_reference IS NOT NULL
                    AND btrim(refund_external_reference) <> '')) NOT VALID;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_debt_allocations_distinct_entries') THEN
        ALTER TABLE finance_schema.customer_debt_allocations
            ADD CONSTRAINT ck_debt_allocations_distinct_entries
            CHECK (repayment_entry_id <> charge_entry_id) NOT VALID;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_permissions_permission_scope') THEN
        ALTER TABLE authorization_schema.permissions
            ADD CONSTRAINT ck_permissions_permission_scope
            CHECK (permission_scope IS NULL
                OR permission_scope IN ('MERCHANT', 'STORE', 'GROUP', 'SYSTEM', 'BUSINESS')) NOT VALID;
    END IF;

    -- Mã ngành khớp INDUSTRY_CATEGORIES (setup wizard); null = dùng chung.
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_product_templates_business_activity') THEN
        ALTER TABLE product_schema.product_templates
            ADD CONSTRAINT ck_product_templates_business_activity
            CHECK (business_activity_code IS NULL
                OR business_activity_code IN ('FNB', 'RETAIL_FASHION', 'RETAIL_GROCERY',
                    'RETAIL_ELECTRONICS', 'RETAIL_GENERAL', 'SERVICE_BEAUTY',
                    'SERVICE_REPAIR', 'SERVICE_HOSPITALITY', 'OTHER')) NOT VALID;
    END IF;
END $$;

-- 5) Một Product chỉ được sinh từ một lần adopt template (V5_76 mới
--    unique theo merchant+template). Lỗi tạo index = có dữ liệu trùng
--    cần đối soát trước, không tự xóa.
CREATE UNIQUE INDEX IF NOT EXISTS uk_pta_product
    ON product_schema.product_template_adoptions (product_id);
