-- Read-only preflight trước khi chạy Flyway tới V5_106/V5_107/V5_108
-- trên DB có dữ liệu UAT/lịch sử. Mọi query phải trả 0 dòng; có dòng
-- nào thì đối soát thủ công, KHÔNG tự sửa/xóa, không flyway repair.

-- 1) Allocation lệch merchant/customer với entry (FK composite V5_106)
SELECT a.id, a.merchant_id, a.customer_id, 'repayment' AS side
  FROM finance_schema.customer_debt_allocations a
  JOIN finance_schema.customer_debt_entries e ON e.id = a.repayment_entry_id
 WHERE e.merchant_id <> a.merchant_id OR e.customer_id <> a.customer_id
UNION ALL
SELECT a.id, a.merchant_id, a.customer_id, 'charge'
  FROM finance_schema.customer_debt_allocations a
  JOIN finance_schema.customer_debt_entries e ON e.id = a.charge_entry_id
 WHERE e.merchant_id <> a.merchant_id OR e.customer_id <> a.customer_id;

-- 2) Allocation sai loại entry (trigger V5_107)
SELECT a.id, r.entry_type AS repayment_type, c.entry_type AS charge_type
  FROM finance_schema.customer_debt_allocations a
  JOIN finance_schema.customer_debt_entries r ON r.id = a.repayment_entry_id
  JOIN finance_schema.customer_debt_entries c ON c.id = a.charge_entry_id
 WHERE c.entry_type <> 'CHARGE'
    OR r.entry_type NOT IN ('REPAYMENT', 'RETURN_ADJUSTMENT');

-- 3) Tổng allocation vượt entry giảm nợ / CHARGE gốc (V5_108)
SELECT repayment_entry_id, SUM(amount) AS allocated
  FROM finance_schema.customer_debt_allocations
 GROUP BY repayment_entry_id
HAVING SUM(amount) > (SELECT amount FROM finance_schema.customer_debt_entries e
                       WHERE e.id = repayment_entry_id);
SELECT charge_entry_id, SUM(amount) AS allocated
  FROM finance_schema.customer_debt_allocations
 GROUP BY charge_entry_id
HAVING SUM(amount) > (SELECT amount FROM finance_schema.customer_debt_entries e
                       WHERE e.id = charge_entry_id);

-- 4) Repayment lịch sử trước BCR-02 không có allocation: remaining của
-- CHARGE cũ không bị trừ bởi các khoản này (đã biết, đối soát nghiệp vụ,
-- không phải lỗi migration). Liệt kê để Owner biết phạm vi.
SELECT e.id, e.merchant_id, e.customer_id, e.amount, e.created_at
  FROM finance_schema.customer_debt_entries e
 WHERE e.entry_type = 'REPAYMENT'
   AND NOT EXISTS (SELECT 1 FROM finance_schema.customer_debt_allocations a
                    WHERE a.repayment_entry_id = e.id);

-- 5) Constraint NOT VALID còn tồn trước V5_107 (kỳ vọng thấy các
-- constraint V5_104/V5_106 với convalidated = false trước khi migrate)
SELECT conname, conrelid::regclass AS table_name, convalidated
  FROM pg_constraint
 WHERE NOT convalidated
 ORDER BY table_name, conname;

-- 6) V5_85 Flyway history (đổi schema nếu SPRING_FLYWAY_DEFAULT_SCHEMA khác)
SELECT installed_rank, version, description, checksum, success
  FROM merchants_schema.flyway_schema_history WHERE version = '5.85';
SELECT indexdef FROM pg_indexes
 WHERE schemaname = 'authorization_schema' AND tablename = 'business_roles';
