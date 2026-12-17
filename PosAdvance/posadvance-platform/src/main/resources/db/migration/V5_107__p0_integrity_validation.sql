-- GRADUATION-FINAL-01 P0 residual: đóng toàn vẹn allocation nợ và
-- validate constraint NOT VALID của V5_104/V5_106.
-- Forward-only. Nếu dữ liệu cũ vi phạm, VALIDATE dừng migration để
-- đối soát; không tự sửa/xóa dữ liệu. Renumber nếu batch song song
-- đã chiếm V5_107 trước khi push (kiểm tra HEAD thật).

-- 1) FK composite V5_106 ép cùng merchant/customer nhưng chưa ép loại
-- entry: charge phải là CHARGE, phía giảm nợ chỉ REPAYMENT hoặc
-- RETURN_ADJUSTMENT (BCR-02/BCR-03). Trigger bổ sung ở DB, service
-- vẫn là nơi validate remaining dưới advisory lock.
CREATE OR REPLACE FUNCTION finance_schema.validate_debt_allocation_types()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    repayment_type VARCHAR(20);
    charge_type VARCHAR(20);
BEGIN
    SELECT entry_type INTO repayment_type
      FROM finance_schema.customer_debt_entries
     WHERE id = NEW.repayment_entry_id;
    SELECT entry_type INTO charge_type
      FROM finance_schema.customer_debt_entries
     WHERE id = NEW.charge_entry_id;

    IF repayment_type IS NULL OR charge_type IS NULL THEN
        RAISE EXCEPTION 'DEBT_ALLOCATION_ENTRY_NOT_FOUND'
            USING ERRCODE = '23503';
    END IF;
    IF charge_type <> 'CHARGE' THEN
        RAISE EXCEPTION 'DEBT_ALLOCATION_CHARGE_TYPE_INVALID: %', charge_type
            USING ERRCODE = '23514';
    END IF;
    IF repayment_type NOT IN ('REPAYMENT', 'RETURN_ADJUSTMENT') THEN
        RAISE EXCEPTION 'DEBT_ALLOCATION_REPAYMENT_TYPE_INVALID: %', repayment_type
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_validate_debt_allocation_types
    ON finance_schema.customer_debt_allocations;
CREATE TRIGGER trg_validate_debt_allocation_types
    BEFORE INSERT OR UPDATE OF repayment_entry_id, charge_entry_id
    ON finance_schema.customer_debt_allocations
    FOR EACH ROW
    EXECUTE FUNCTION finance_schema.validate_debt_allocation_types();

-- 2) Validate constraint đã thêm NOT VALID ở V5_104. Candidate chưa
-- production; dữ liệu vi phạm phải lộ rõ trước Local Build/UAT thay vì
-- âm thầm tồn tại dưới constraint chưa validate.
ALTER TABLE accounting_schema.posting_obligations
    VALIDATE CONSTRAINT ck_posting_obligations_amounts_nonnegative;
ALTER TABLE accounting_schema.posting_account_mappings
    VALIDATE CONSTRAINT ck_posting_mapping_cogs_pair;
ALTER TABLE accounting_schema.posting_account_mappings
    VALIDATE CONSTRAINT ck_posting_mapping_returns_pair;
ALTER TABLE order_schema.return_cases
    VALIDATE CONSTRAINT ck_return_cases_approved_amounts_nonnegative;
ALTER TABLE order_schema.return_cases
    VALIDATE CONSTRAINT ck_return_cases_refund_method;
ALTER TABLE order_schema.return_cases
    VALIDATE CONSTRAINT ck_return_cases_manual_refund_evidence;
ALTER TABLE finance_schema.customer_debt_allocations
    VALIDATE CONSTRAINT ck_debt_allocations_distinct_entries;
ALTER TABLE authorization_schema.permissions
    VALIDATE CONSTRAINT ck_permissions_permission_scope;
ALTER TABLE product_schema.product_templates
    VALIDATE CONSTRAINT ck_product_templates_business_activity;

-- 3) Validate FK composite allocation của V5_106.
ALTER TABLE finance_schema.customer_debt_allocations
    VALIDATE CONSTRAINT fk_alloc_repayment_scope;
ALTER TABLE finance_schema.customer_debt_allocations
    VALIDATE CONSTRAINT fk_alloc_charge_scope;
