-- Bằng chứng bền vững khoản thu thuộc đúng phân bổ checkout. Trước đây
-- PaymentTransaction chỉ có đơn/phương thức/số tiền nên replay có thể nhận
-- nhầm giao dịch cũ cùng dữ kiện nhưng khác nguồn rồi ghi thêm tiền vào quỹ.
-- Dòng lịch sử giữ allocation_id NULL; mỗi phân bổ chỉ có tối đa một khoản thu.
ALTER TABLE finance_schema.payment_transactions
    ADD COLUMN IF NOT EXISTS allocation_id uuid;

CREATE UNIQUE INDEX IF NOT EXISTS uk_payment_transactions_allocation
    ON finance_schema.payment_transactions(allocation_id)
    WHERE allocation_id IS NOT NULL;
