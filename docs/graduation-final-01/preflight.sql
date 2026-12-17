-- Read-only preflight trước khi chạy Flyway tới V5_109 trên DB có dữ
-- liệu UAT/lịch sử. Mục 1-3, 6, 7 phải trả 0 dòng vi phạm; mục 4 liệt
-- kê đối soát nghiệp vụ, mục 5 liệt kê NOT VALID kỳ vọng trước V5_107.
-- Có dòng vi phạm thì đối soát thủ công, KHÔNG tự sửa/xóa, không FIFO,
-- không flyway repair/reset.
--   psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f docs/graduation-final-01/preflight.sql
-- DB chưa có bảng debt (cũ hơn V5_95/V5_97 hoặc fresh): mỗi mục kiểm
-- tra to_regclass trước, thiếu bảng thì báo NOTICE SKIP và trả 0 dòng
-- thay vì lỗi "relation does not exist". Các query động nằm trong DO
-- block nên không bị parse khi bảng chưa tồn tại; kết quả vi phạm được
-- RAISE NOTICE kèm id để đối soát (psql hiện NOTICE, không cần bảng tạm).

-- 1) Allocation lệch merchant/customer với entry (FK composite V5_106)
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('finance_schema.customer_debt_allocations') IS NULL
     OR to_regclass('finance_schema.customer_debt_entries') IS NULL THEN
    RAISE NOTICE '1) SKIP: debt tables not present yet'; RETURN;
  END IF;
  FOR r IN
    SELECT a.id, 'repayment' AS side FROM finance_schema.customer_debt_allocations a
      JOIN finance_schema.customer_debt_entries e ON e.id = a.repayment_entry_id
     WHERE e.merchant_id <> a.merchant_id OR e.customer_id <> a.customer_id
    UNION ALL
    SELECT a.id, 'charge' FROM finance_schema.customer_debt_allocations a
      JOIN finance_schema.customer_debt_entries e ON e.id = a.charge_entry_id
     WHERE e.merchant_id <> a.merchant_id OR e.customer_id <> a.customer_id
  LOOP n := n + 1; RAISE NOTICE '1) VIOLATION allocation=% side=%', r.id, r.side; END LOOP;
  RAISE NOTICE '1) total violations: % (must be 0)', n;
END $$;

-- 2) Allocation sai loại entry (trigger V5_107)
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('finance_schema.customer_debt_allocations') IS NULL
     OR to_regclass('finance_schema.customer_debt_entries') IS NULL THEN
    RAISE NOTICE '2) SKIP: debt tables not present yet'; RETURN;
  END IF;
  FOR r IN
    SELECT a.id, rp.entry_type AS repayment_type, c.entry_type AS charge_type
      FROM finance_schema.customer_debt_allocations a
      JOIN finance_schema.customer_debt_entries rp ON rp.id = a.repayment_entry_id
      JOIN finance_schema.customer_debt_entries c  ON c.id  = a.charge_entry_id
     WHERE c.entry_type <> 'CHARGE'
        OR rp.entry_type NOT IN ('REPAYMENT', 'RETURN_ADJUSTMENT')
  LOOP n := n + 1; RAISE NOTICE '2) VIOLATION allocation=% repayment_type=% charge_type=%', r.id, r.repayment_type, r.charge_type; END LOOP;
  RAISE NOTICE '2) total violations: % (must be 0)', n;
END $$;

-- 3) Tổng allocation vượt entry giảm nợ / CHARGE gốc (V5_108)
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('finance_schema.customer_debt_allocations') IS NULL
     OR to_regclass('finance_schema.customer_debt_entries') IS NULL THEN
    RAISE NOTICE '3) SKIP: debt tables not present yet'; RETURN;
  END IF;
  FOR r IN
    SELECT 'repayment' AS side, repayment_entry_id AS entry_id, SUM(amount) AS allocated
      FROM finance_schema.customer_debt_allocations GROUP BY repayment_entry_id
    HAVING SUM(amount) > (SELECT amount FROM finance_schema.customer_debt_entries e WHERE e.id = repayment_entry_id)
    UNION ALL
    SELECT 'charge', charge_entry_id, SUM(amount)
      FROM finance_schema.customer_debt_allocations GROUP BY charge_entry_id
    HAVING SUM(amount) > (SELECT amount FROM finance_schema.customer_debt_entries e WHERE e.id = charge_entry_id)
  LOOP n := n + 1; RAISE NOTICE '3) VIOLATION side=% entry=% allocated=%', r.side, r.entry_id, r.allocated; END LOOP;
  RAISE NOTICE '3) total violations: % (must be 0)', n;
END $$;

-- 4) Entry giảm nợ lịch sử chưa phân bổ hết: chưa có allocation nào
-- (trước BCR-02) HOẶC mới phân bổ một phần (allocated < amount).
-- Remaining-by-allocation của CHARGE cũ bị thổi phồng bởi phần chưa
-- phân bổ; service chặn thu/điều chỉnh mới cho tới khi đối soát thủ
-- công đúng tổng từng entry (không FIFO). Liệt kê để Owner biết phạm
-- vi: entry, số tiền gốc, đã phân bổ, còn chưa phân bổ.
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('finance_schema.customer_debt_entries') IS NULL THEN
    RAISE NOTICE '4) SKIP: customer_debt_entries not present yet'; RETURN;
  END IF;
  IF to_regclass('finance_schema.customer_debt_allocations') IS NULL THEN
    -- Chưa có bảng allocation: mọi entry giảm nợ đều chưa phân bổ.
    FOR r IN
      SELECT e.id, e.merchant_id, e.customer_id, e.entry_type, e.amount,
             0::numeric AS allocated, e.amount AS unallocated, e.created_at
        FROM finance_schema.customer_debt_entries e
       WHERE e.entry_type IN ('REPAYMENT', 'RETURN_ADJUSTMENT')
       ORDER BY e.merchant_id, e.customer_id, e.created_at
    LOOP n := n + 1; RAISE NOTICE '4) LEGACY entry=% merchant=% customer=% type=% amount=% allocated=% unallocated=% created_at=%',
      r.id, r.merchant_id, r.customer_id, r.entry_type, r.amount, r.allocated, r.unallocated, r.created_at; END LOOP;
  ELSE
    FOR r IN
      SELECT e.id, e.merchant_id, e.customer_id, e.entry_type, e.amount,
             COALESCE(SUM(a.amount), 0) AS allocated,
             e.amount - COALESCE(SUM(a.amount), 0) AS unallocated,
             e.created_at
        FROM finance_schema.customer_debt_entries e
        LEFT JOIN finance_schema.customer_debt_allocations a
               ON a.repayment_entry_id = e.id
       WHERE e.entry_type IN ('REPAYMENT', 'RETURN_ADJUSTMENT')
       GROUP BY e.id, e.merchant_id, e.customer_id, e.entry_type, e.amount, e.created_at
      HAVING COALESCE(SUM(a.amount), 0) < e.amount
       ORDER BY e.merchant_id, e.customer_id, e.created_at
    LOOP n := n + 1; RAISE NOTICE '4) LEGACY entry=% merchant=% customer=% type=% amount=% allocated=% unallocated=% created_at=%',
      r.id, r.merchant_id, r.customer_id, r.entry_type, r.amount, r.allocated, r.unallocated, r.created_at; END LOOP;
  END IF;
  RAISE NOTICE '4) legacy entries needing manual reconciliation: % (listing only, not a migration error)', n;
END $$;

-- 5) Constraint NOT VALID còn tồn trước V5_107 (kỳ vọng thấy các
-- constraint V5_104/V5_106 với convalidated = false trước khi migrate)
SELECT conname, conrelid::regclass AS table_name, convalidated
  FROM pg_constraint
 WHERE NOT convalidated
 ORDER BY table_name, conname;

-- 6) V5_85 Flyway history (đổi schema nếu SPRING_FLYWAY_DEFAULT_SCHEMA
-- khác). Bảng history chưa tồn tại (DB fresh) thì SKIP, không lỗi.
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('merchants_schema.flyway_schema_history') IS NULL THEN
    RAISE NOTICE '6) SKIP: flyway_schema_history not present yet (fresh DB)'; RETURN;
  END IF;
  FOR r IN
    SELECT installed_rank, version, description, checksum, success
      FROM merchants_schema.flyway_schema_history WHERE version = '5.85'
  LOOP n := n + 1; RAISE NOTICE '6) flyway 5.85 rank=% description=% checksum=% success=%',
    r.installed_rank, r.description, r.checksum, r.success; END LOOP;
  RAISE NOTICE '6) flyway 5.85 rows: % (if success=true and checksum differs from current file: STOP, Owner decides repair)', n;
END $$;
SELECT indexdef FROM pg_indexes
 WHERE schemaname = 'authorization_schema' AND tablename = 'business_roles';

-- 7) Tổng công nợ lịch sử theo Merchant+khách (guard V5_109): tổng
-- credit (REPAYMENT + RETURN_ADJUSTMENT) không được vượt tổng CHARGE;
-- balance âm nghĩa là đã thu vượt từ trước. Phải 0 dòng vi phạm; có
-- dòng thì đối soát nghiệp vụ trước migrate, không tự sửa/xóa, và
-- V5_109 trigger sẽ chặn credit mới vượt tổng CHARGE.
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('finance_schema.customer_debt_entries') IS NULL THEN
    RAISE NOTICE '7) SKIP: customer_debt_entries not present yet'; RETURN;
  END IF;
  FOR r IN
    SELECT merchant_id, customer_id,
           COALESCE(SUM(amount) FILTER (WHERE entry_type = 'CHARGE'), 0) AS total_charge,
           COALESCE(SUM(amount) FILTER (WHERE entry_type IN ('REPAYMENT', 'RETURN_ADJUSTMENT')), 0) AS total_credit,
           COALESCE(SUM(amount) FILTER (WHERE entry_type = 'CHARGE'), 0)
             - COALESCE(SUM(amount) FILTER (WHERE entry_type IN ('REPAYMENT', 'RETURN_ADJUSTMENT')), 0) AS balance
      FROM finance_schema.customer_debt_entries
     GROUP BY merchant_id, customer_id
    HAVING COALESCE(SUM(amount) FILTER (WHERE entry_type IN ('REPAYMENT', 'RETURN_ADJUSTMENT')), 0)
         > COALESCE(SUM(amount) FILTER (WHERE entry_type = 'CHARGE'), 0)
     ORDER BY merchant_id, customer_id
  LOOP n := n + 1; RAISE NOTICE '7) VIOLATION merchant=% customer=% total_charge=% total_credit=% balance=%',
    r.merchant_id, r.customer_id, r.total_charge, r.total_credit, r.balance; END LOOP;
  RAISE NOTICE '7) total violations: % (must be 0)', n;
END $$;

-- 8) Mapping APPROVED chồng lấn hiệu lực (guard V5_110): phải 0 cặp.
-- Bảng chưa tồn tại (DB fresh/chưa tới V5_90) thì SKIP.
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('accounting_schema.posting_account_mappings') IS NULL THEN
    RAISE NOTICE '8) SKIP: posting_account_mappings not present yet'; RETURN;
  END IF;
  FOR r IN
    SELECT a.merchant_id, a.event_type, a.id AS id_a, b.id AS id_b,
           a.effective_from AS from_a, a.effective_to AS to_a,
           b.effective_from AS from_b, b.effective_to AS to_b
      FROM accounting_schema.posting_account_mappings a
      JOIN accounting_schema.posting_account_mappings b
        ON b.merchant_id = a.merchant_id AND b.event_type = a.event_type
       AND b.status = 'APPROVED' AND b.id > a.id
       AND b.effective_from < COALESCE(a.effective_to, DATE 'infinity')
       AND a.effective_from < COALESCE(b.effective_to, DATE 'infinity')
     WHERE a.status = 'APPROVED'
     ORDER BY a.merchant_id, a.event_type
  LOOP n := n + 1; RAISE NOTICE '8) VIOLATION merchant=% event=% mapping_a=% [% , %) mapping_b=% [% , %)',
    r.merchant_id, r.event_type, r.id_a, r.from_a, r.to_a, r.id_b, r.from_b, r.to_b; END LOOP;
  RAISE NOTICE '8) total violations: % (must be 0)', n;
END $$;

-- 9) delegable lệch grant_classification (CHECK V5_110): phải 0 dòng.
DO $$
DECLARE r record; n int := 0;
BEGIN
  IF to_regclass('authorization_schema.permissions') IS NULL THEN
    RAISE NOTICE '9) SKIP: permissions not present yet'; RETURN;
  END IF;
  FOR r IN
    SELECT code, delegable, grant_classification
      FROM authorization_schema.permissions
     WHERE grant_classification IS NOT NULL
       AND delegable IS DISTINCT FROM (grant_classification = 'REDELEGABLE')
     ORDER BY code
  LOOP n := n + 1; RAISE NOTICE '9) VIOLATION code=% delegable=% grant_classification=%',
    r.code, r.delegable, r.grant_classification; END LOOP;
  RAISE NOTICE '9) total violations: % (must be 0)', n;
END $$;
