-- GRADUATION-FINAL-01: legacy debt repayment chưa allocation + chống thu vượt.
-- Repayment trước BCR-02 không có allocation: balance() đã trừ nhưng
-- remaining theo allocation thì chưa, nên remaining bị thổi phồng.
-- Service chặn giao dịch giảm nợ mới khi còn legacy chưa phân bổ và
-- cung cấp đối soát thủ công từng entry (không FIFO, không sửa lịch sử).
-- Migration này là lớp phòng thủ DB: tổng entry giảm nợ của một khách
-- không bao giờ vượt tổng CHARGE, kể cả khi ghi trực tiếp ngoài service.
-- Renumber nếu batch song song đã chiếm V5_109 (kiểm tra HEAD thật).
-- Không backfill allocation, không sửa dữ liệu lịch sử.

CREATE OR REPLACE FUNCTION finance_schema.guard_debt_credit_not_overcollected()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    total_charges NUMERIC(19,2);
    total_credits NUMERIC(19,2);
BEGIN
    -- INSERT CHARGE mới luôn tăng tổng nợ nên không thể gây thu vượt;
    -- UPDATE hạ CHARGE thì phải kiểm tra như entry giảm nợ.
    IF TG_OP = 'INSERT' AND NEW.entry_type = 'CHARGE' THEN
        RETURN NEW;
    END IF;
    -- Cùng khóa advisory theo khách với CustomerDebtService để hai
    -- giao dịch giảm nợ song song (repay / return adjustment / ghi
    -- trực tiếp) tuần tự hóa trước khi so tổng, tránh cùng qua kiểm tra.
    PERFORM pg_advisory_xact_lock(
        hashtextextended(NEW.merchant_id::text || ':' || NEW.customer_id::text, 0));
    SELECT COALESCE(SUM(amount),0) INTO total_charges
      FROM finance_schema.customer_debt_entries
     WHERE merchant_id = NEW.merchant_id AND customer_id = NEW.customer_id
       AND entry_type = 'CHARGE'
       AND id <> NEW.id;
    IF NEW.entry_type = 'CHARGE' THEN
        total_charges := total_charges + NEW.amount;
    END IF;
    SELECT COALESCE(SUM(amount),0) INTO total_credits
      FROM finance_schema.customer_debt_entries
     WHERE merchant_id = NEW.merchant_id AND customer_id = NEW.customer_id
       AND entry_type IN ('REPAYMENT', 'RETURN_ADJUSTMENT')
       AND id <> NEW.id;
    IF total_credits + CASE WHEN NEW.entry_type = 'CHARGE' THEN 0 ELSE NEW.amount END
           > total_charges THEN
        RAISE EXCEPTION 'DEBT_CREDIT_EXCEEDS_TOTAL_CHARGES'
            USING ERRCODE = '23514';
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
