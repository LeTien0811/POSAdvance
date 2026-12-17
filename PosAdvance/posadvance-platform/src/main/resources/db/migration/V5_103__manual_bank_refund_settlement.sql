-- Hoàn tiền chuyển khoản thủ công (bank/PayOS): lưu phương thức quyết toán,
-- quỹ chi và mã giao dịch bên ngoài làm bằng chứng. Không có provider refund.
ALTER TABLE order_schema.return_cases
    ADD COLUMN IF NOT EXISTS refund_method varchar(32),
    ADD COLUMN IF NOT EXISTS refund_money_account_id uuid,
    ADD COLUMN IF NOT EXISTS refund_external_reference varchar(128);
