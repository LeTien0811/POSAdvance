-- GRADUATION-FINAL-01 migration integrity residual sau V5_104..V5_109.
-- Forward-only, không sửa migration đã áp dụng, không sửa/xóa dữ liệu.
-- Renumber nếu batch song song đã chiếm V5_110 (kiểm tra HEAD thật).
--
-- 1) Sổ nợ bất biến: V5_108 chặn sửa entry đã phân bổ, V5_109 chặn
--    thu vượt ở INSERT/UPDATE phía NEW. Còn hở:
--    a) DELETE allocation/entry xóa chứng từ lịch sử, thổi phồng
--       remaining và phá đối soát BCR-02/BCR-03.
--    b) UPDATE chuyển CHARGE sang merchant/customer khác chỉ được
--       kiểm tra ở scope NEW; scope OLD có thể còn credit vượt CHARGE.
--    Thay function guard V5_109 bằng bản kiểm tra cả OLD lẫn NEW và
--    thêm guard DELETE. Entry ghi sai phải ghi bút toán điều chỉnh mới,
--    không xóa/sửa tại chỗ (FIN-07).

CREATE OR REPLACE FUNCTION finance_schema.guard_debt_credit_not_overcollected()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    scope RECORD;
    total_charges NUMERIC(19,2);
    total_credits NUMERIC(19,2);
    self_id UUID;
BEGIN
    self_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.id ELSE NEW.id END;
    IF TG_OP = 'INSERT' AND NEW.entry_type = 'CHARGE' THEN
        RETURN NEW;
    END IF;

    -- Kiểm tra scope NEW (INSERT/UPDATE) và scope OLD khi UPDATE đổi
    -- merchant/customer: rời khỏi scope cũ cũng không được để lại
    -- credit vượt tổng CHARGE ở scope đó. Khóa advisory theo từng
    -- scope theo thứ tự cố định để tránh deadlock hai chiều.
    FOR scope IN
        SELECT DISTINCT merchant_id, customer_id
          FROM (VALUES
                (CASE WHEN TG_OP = 'DELETE' THEN OLD.merchant_id ELSE NEW.merchant_id END,
                 CASE WHEN TG_OP = 'DELETE' THEN OLD.customer_id ELSE NEW.customer_id END),
                (CASE WHEN TG_OP = 'UPDATE' THEN OLD.merchant_id END,
                 CASE WHEN TG_OP = 'UPDATE' THEN OLD.customer_id END)
               ) AS s(merchant_id, customer_id)
         WHERE merchant_id IS NOT NULL AND customer_id IS NOT NULL
         ORDER BY merchant_id::text, customer_id::text
    LOOP
        PERFORM pg_advisory_xact_lock(
            hashtextextended(scope.merchant_id::text || ':' || scope.customer_id::text, 0));

        SELECT COALESCE(SUM(amount),0) INTO total_charges
          FROM finance_schema.customer_debt_entries
         WHERE merchant_id = scope.merchant_id
           AND customer_id = scope.customer_id
           AND entry_type = 'CHARGE'
           AND id <> self_id;
        SELECT COALESCE(SUM(amount),0) INTO total_credits
          FROM finance_schema.customer_debt_entries
         WHERE merchant_id = scope.merchant_id
           AND customer_id = scope.customer_id
           AND entry_type IN ('REPAYMENT', 'RETURN_ADJUSTMENT')
           AND id <> self_id;

        IF TG_OP <> 'DELETE'
           AND NEW.merchant_id = scope.merchant_id
           AND NEW.customer_id = scope.customer_id THEN
            IF NEW.entry_type = 'CHARGE' THEN
                total_charges := total_charges + NEW.amount;
            ELSE
                total_credits := total_credits + NEW.amount;
            END IF;
        END IF;

        IF total_credits > total_charges THEN
            RAISE EXCEPTION 'DEBT_CREDIT_EXCEEDS_TOTAL_CHARGES'
                USING ERRCODE = '23514';
        END IF;
    END LOOP;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_debt_credit_not_overcollected
    ON finance_schema.customer_debt_entries;
CREATE TRIGGER trg_guard_debt_credit_not_overcollected
    BEFORE INSERT OR UPDATE OF merchant_id, customer_id, entry_type, amount
    ON finance_schema.customer_debt_entries
    FOR EACH ROW
    EXECUTE FUNCTION finance_schema.guard_debt_credit_not_overcollected();

CREATE OR REPLACE FUNCTION finance_schema.guard_debt_ledger_immutable_delete()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'DEBT_LEDGER_IMMUTABLE_DELETE_FORBIDDEN'
        USING ERRCODE = '23514';
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_debt_entry_delete
    ON finance_schema.customer_debt_entries;
CREATE TRIGGER trg_guard_debt_entry_delete
    BEFORE DELETE ON finance_schema.customer_debt_entries
    FOR EACH ROW
    EXECUTE FUNCTION finance_schema.guard_debt_ledger_immutable_delete();

DROP TRIGGER IF EXISTS trg_guard_debt_allocation_delete
    ON finance_schema.customer_debt_allocations;
CREATE TRIGGER trg_guard_debt_allocation_delete
    BEFORE DELETE ON finance_schema.customer_debt_allocations
    FOR EACH ROW
    EXECUTE FUNCTION finance_schema.guard_debt_ledger_immutable_delete();

-- 2) Mapping APPROVED chồng lấn: service approve đã advisory lock
--    (par9) nhưng ghi trực tiếp/đường khác vẫn tạo hai bản APPROVED
--    cùng merchant+event chồng hiệu lực, resolver chọn không xác định.
--    Trigger dùng cùng khóa advisory merchant:event với service
--    (hashtextextended(merchantId || ':SALE', 0) cho event SALE;
--    tổng quát hóa theo event_type) rồi kiểm tra nửa mở
--    [effective_from, effective_to). RETIRED/DRAFT không bị chặn,
--    retry nghĩa vụ cũ theo policy_version không bị ảnh hưởng.
CREATE OR REPLACE FUNCTION accounting_schema.guard_posting_mapping_no_approved_overlap()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.status <> 'APPROVED' THEN
        RETURN NEW;
    END IF;
    PERFORM pg_advisory_xact_lock(
        hashtextextended(NEW.merchant_id || ':' || NEW.event_type, 0));
    IF EXISTS (
        SELECT 1
          FROM accounting_schema.posting_account_mappings other
         WHERE other.id <> NEW.id
           AND other.merchant_id = NEW.merchant_id
           AND other.event_type = NEW.event_type
           AND other.status = 'APPROVED'
           AND other.effective_from < COALESCE(NEW.effective_to, DATE 'infinity')
           AND NEW.effective_from < COALESCE(other.effective_to, DATE 'infinity')
    ) THEN
        RAISE EXCEPTION 'POSTING_MAPPING_APPROVED_OVERLAP'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_posting_mapping_overlap
    ON accounting_schema.posting_account_mappings;
CREATE TRIGGER trg_guard_posting_mapping_overlap
    BEFORE INSERT OR UPDATE OF merchant_id, event_type, status,
        effective_from, effective_to
    ON accounting_schema.posting_account_mappings
    FOR EACH ROW
    EXECUTE FUNCTION accounting_schema.guard_posting_mapping_no_approved_overlap();

-- 3) delegable (V5_77) là cột legacy, grant_classification (V5_82)
--    là nguồn runtime; V5_105 chỉ đồng bộ một lần. CHECK giữ hai cột
--    nhất quán cho ghi mới, VALIDATE lộ dữ liệu lệch còn lại thay vì
--    để consumer cũ đọc sai quyền ủy quyền. Mã chưa phân loại
--    (NULL) không bị ép, giữ fail-closed.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_permissions_delegable_grant_classification') THEN
        ALTER TABLE authorization_schema.permissions
            ADD CONSTRAINT ck_permissions_delegable_grant_classification
            CHECK (grant_classification IS NULL
                OR delegable = (grant_classification = 'REDELEGABLE')) NOT VALID;
    END IF;
END $$;

ALTER TABLE authorization_schema.permissions
    VALIDATE CONSTRAINT ck_permissions_delegable_grant_classification;
