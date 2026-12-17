-- GRADUATION-FINAL-01 P0 residual sau V5_106/V5_107.
-- FK composite ép cùng merchant/customer, trigger V5_107 ép loại entry.
-- Còn thiếu ở DB: (1) tổng allocation không vượt số tiền của entry giảm
-- nợ và của CHARGE gốc; (2) entry đã được phân bổ không bị sửa
-- merchant/customer/type/amount làm sai lệch sổ nợ lịch sử.
-- Service BCR-02/BCR-03 vẫn validate remaining dưới advisory lock;
-- đây là lớp phòng thủ DB, không thay business logic.
-- Renumber nếu batch song song đã chiếm V5_108 (kiểm tra HEAD thật).

CREATE OR REPLACE FUNCTION finance_schema.validate_debt_allocation_amounts()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    repayment_amount NUMERIC(19,2);
    charge_amount NUMERIC(19,2);
    allocated_to_repayment NUMERIC(19,2);
    allocated_to_charge NUMERIC(19,2);
BEGIN
    -- Khóa hai entry theo thứ tự id cố định để hai allocation song song
    -- cùng khoản không cùng qua kiểm tra tổng (tránh deadlock chéo).
    PERFORM 1 FROM finance_schema.customer_debt_entries
     WHERE id IN (NEW.repayment_entry_id, NEW.charge_entry_id)
     ORDER BY id
       FOR UPDATE;

    SELECT amount INTO repayment_amount
      FROM finance_schema.customer_debt_entries
     WHERE id = NEW.repayment_entry_id;
    SELECT amount INTO charge_amount
      FROM finance_schema.customer_debt_entries
     WHERE id = NEW.charge_entry_id;

    SELECT COALESCE(SUM(amount),0) INTO allocated_to_repayment
      FROM finance_schema.customer_debt_allocations
     WHERE repayment_entry_id = NEW.repayment_entry_id
       AND id <> NEW.id;
    SELECT COALESCE(SUM(amount),0) INTO allocated_to_charge
      FROM finance_schema.customer_debt_allocations
     WHERE charge_entry_id = NEW.charge_entry_id
       AND id <> NEW.id;

    IF allocated_to_repayment + NEW.amount > repayment_amount THEN
        RAISE EXCEPTION 'DEBT_ALLOCATION_EXCEEDS_REPAYMENT_AMOUNT'
            USING ERRCODE = '23514';
    END IF;
    IF allocated_to_charge + NEW.amount > charge_amount THEN
        RAISE EXCEPTION 'DEBT_ALLOCATION_EXCEEDS_CHARGE_AMOUNT'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_validate_debt_allocation_amounts
    ON finance_schema.customer_debt_allocations;
CREATE TRIGGER trg_validate_debt_allocation_amounts
    BEFORE INSERT OR UPDATE OF repayment_entry_id, charge_entry_id, amount
    ON finance_schema.customer_debt_allocations
    FOR EACH ROW
    EXECUTE FUNCTION finance_schema.validate_debt_allocation_amounts();

-- Entry đã tham gia allocation là chứng từ lịch sử: không sửa các
-- trường quyết định scope/loại/số tiền. Ghi bút toán điều chỉnh mới
-- thay vì sửa tại chỗ (nhất quán sổ nợ bất biến FIN-07/BCR-02).
CREATE OR REPLACE FUNCTION finance_schema.guard_allocated_debt_entry()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF (NEW.merchant_id, NEW.customer_id, NEW.entry_type, NEW.amount)
       IS DISTINCT FROM
       (OLD.merchant_id, OLD.customer_id, OLD.entry_type, OLD.amount)
       AND EXISTS (SELECT 1 FROM finance_schema.customer_debt_allocations
                    WHERE repayment_entry_id = OLD.id
                       OR charge_entry_id = OLD.id) THEN
        RAISE EXCEPTION 'DEBT_ENTRY_ALLOCATED_IMMUTABLE'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_allocated_debt_entry
    ON finance_schema.customer_debt_entries;
CREATE TRIGGER trg_guard_allocated_debt_entry
    BEFORE UPDATE OF merchant_id, customer_id, entry_type, amount
    ON finance_schema.customer_debt_entries
    FOR EACH ROW
    EXECUTE FUNCTION finance_schema.guard_allocated_debt_entry();
