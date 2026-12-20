-- Hoàn đơn thuần nợ ghi refund_method='DEBT_ADJUSTMENT', hoàn tiền mặt +
-- chuyển khoản ghi 'SPLIT' (RefundExecutionService), nhưng CHECK từ V5_104
-- chỉ cho NULL/CASH/MANUAL_BANK_TRANSFER nên PostgreSQL từ chối lúc chốt
-- hoàn. Nới đúng CHECK này; không sửa migration đã chạy, không dùng NULL
-- để lách. Ca thuần nợ chốt REFUNDED chỉ giảm nợ, không chi tiền.
ALTER TABLE order_schema.return_cases
    DROP CONSTRAINT IF EXISTS ck_return_cases_refund_method;

ALTER TABLE order_schema.return_cases
    ADD CONSTRAINT ck_return_cases_refund_method
    CHECK (refund_method IS NULL
        OR refund_method IN ('CASH', 'MANUAL_BANK_TRANSFER', 'DEBT_ADJUSTMENT', 'SPLIT'));

-- SPLIT chỉ được code ghi khi có cả tiền mặt + chuyển khoản, nên phần
-- chuyển khoản vẫn bắt buộc quỹ nhận/chi + mã giao dịch như hoàn chuyển
-- khoản thuần. Nới đúng CHECK chứng từ hiện hữu thêm SPLIT rồi VALIDATE
-- lại ngay trong migration này: V5_107 đã validate CHECK cũ nên không được
-- hạ xuống NOT VALID. Không đụng ràng buộc chứng từ nào khác.
ALTER TABLE order_schema.return_cases
    DROP CONSTRAINT IF EXISTS ck_return_cases_manual_refund_evidence;

ALTER TABLE order_schema.return_cases
    ADD CONSTRAINT ck_return_cases_manual_refund_evidence
    CHECK ((refund_method IS DISTINCT FROM 'MANUAL_BANK_TRANSFER'
            AND refund_method IS DISTINCT FROM 'SPLIT')
        OR (refund_money_account_id IS NOT NULL
            AND refund_external_reference IS NOT NULL
            AND btrim(refund_external_reference) <> '')) NOT VALID;

ALTER TABLE order_schema.return_cases
    VALIDATE CONSTRAINT ck_return_cases_manual_refund_evidence;
