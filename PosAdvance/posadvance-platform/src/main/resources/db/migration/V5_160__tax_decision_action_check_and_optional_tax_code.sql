-- V5_160 (TAX-CONFIG-FIX2): sua loi runtime POST /tax/profiles/configuration
-- ghi action='CONFIGURE' vi pham check cu, va bo bat buoc ma so thue.
--
-- Nguyen nhan: V5_159 do constraint can go bang regex 'action.*IN' /
-- 'approval_status.*IN' tren pg_get_constraintdef(), nhung PostgreSQL chuan
-- hoa CHECK (x IN (...)) thanh CHECK (((x)::text = ANY ((ARRAY[...])::text[])))
-- nen regex khong khop, check cu (V5_17/V5_16) con ton tai song song voi ck
-- moi cua V5_159. V5_159 da chay (checksum) nen khong sua; migration nay go
-- check cu theo ten da biet kem kiem chung dinh nghia da chuan hoa, quet
-- them moi check cung dang (de phong ten khac), roi assert chi con dung mot
-- CHECK enum cho moi cot va no chua gia tri moi (CONFIGURE/CONFIGURED).
-- Nhan dien check enum bang noi dung da chuan hoa: chua ten cot va cac gia
-- tri dac trung ('SUBMIT' cho action; 'DRAFT' + 'INACTIVE' cho
-- approval_status) — cach nay khong cham cac CHECK khac cung nhac cot do
-- (vd approval_status <> 'APPROVED' OR ..., ck configured/filing_period,
-- turnover_tax_rule_versions o bang khac).
--
-- Dong thoi: taxpayer_profile_versions.tax_code bo NOT NULL (ma so thue
-- khong con la dieu kien luu cau hinh); neu co gia tri thi van khong duoc
-- rong. legal_name giu nguyen NOT NULL + check khong rong.

SET LOCAL lock_timeout = '5s';

LOCK TABLE accounting_schema.tax_profile_decision_events,
           accounting_schema.taxpayer_profile_versions
IN ACCESS EXCLUSIVE MODE;

-- (1) action: go check cu thieu CONFIGURE, assert chi con mot check chua CONFIGURE.
DO $$
DECLARE
    c record;
    def text;
    remaining integer;
    with_configure integer;
BEGIN
    -- Ten da biet (auto-generated tu V5_17): kiem chung truoc khi go.
    SELECT pg_get_constraintdef(oid) INTO def
    FROM pg_constraint
    WHERE conrelid = 'accounting_schema.tax_profile_decision_events'::regclass
      AND contype = 'c'
      AND conname = 'tax_profile_decision_events_action_check';
    IF FOUND THEN
        IF def NOT LIKE '%action%' OR def NOT LIKE '%''SUBMIT''%'
           OR def LIKE '%''CONFIGURE''%' THEN
            RAISE EXCEPTION 'V5_160: tax_profile_decision_events_action_check has unexpected definition: %', def;
        END IF;
        ALTER TABLE accounting_schema.tax_profile_decision_events
            DROP CONSTRAINT tax_profile_decision_events_action_check;
        RAISE NOTICE 'V5_160: dropped legacy action check tax_profile_decision_events_action_check';
    END IF;

    -- Quet moi check enum action con lai ma thieu CONFIGURE (ten bat ky).
    FOR c IN
        SELECT conname, pg_get_constraintdef(oid) AS def
        FROM pg_constraint
        WHERE conrelid = 'accounting_schema.tax_profile_decision_events'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%action%'
          AND pg_get_constraintdef(oid) LIKE '%''SUBMIT''%'
          AND pg_get_constraintdef(oid) NOT LIKE '%''CONFIGURE''%'
    LOOP
        EXECUTE format('ALTER TABLE accounting_schema.tax_profile_decision_events DROP CONSTRAINT %I', c.conname);
        RAISE NOTICE 'V5_160: dropped legacy action check % (%)', c.conname, c.def;
    END LOOP;

    -- Dam bao ck cua V5_159 ton tai va dung noi dung.
    SELECT pg_get_constraintdef(oid) INTO def
    FROM pg_constraint
    WHERE conrelid = 'accounting_schema.tax_profile_decision_events'::regclass
      AND contype = 'c'
      AND conname = 'ck_tax_decision_events_action';
    IF NOT FOUND THEN
        ALTER TABLE accounting_schema.tax_profile_decision_events
            ADD CONSTRAINT ck_tax_decision_events_action
                CHECK (action IN ('SUBMIT', 'APPROVE', 'REJECT', 'SUPERSEDE', 'REVOKE', 'CONFIGURE'));
    ELSIF def NOT LIKE '%action%' OR def NOT LIKE '%''SUBMIT''%'
          OR def NOT LIKE '%''CONFIGURE''%' THEN
        RAISE EXCEPTION 'V5_160: ck_tax_decision_events_action has unexpected definition: %', def;
    END IF;

    -- Assert: dung mot CHECK enum action, va no chua CONFIGURE.
    SELECT count(*),
           count(*) FILTER (WHERE pg_get_constraintdef(oid) LIKE '%''CONFIGURE''%')
      INTO remaining, with_configure
    FROM pg_constraint
    WHERE conrelid = 'accounting_schema.tax_profile_decision_events'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) LIKE '%action%'
      AND pg_get_constraintdef(oid) LIKE '%''SUBMIT''%';
    IF remaining <> 1 OR with_configure <> 1 THEN
        RAISE EXCEPTION 'V5_160: expected exactly one action CHECK containing CONFIGURE, found % action CHECK(s), % with CONFIGURE',
            remaining, with_configure;
    END IF;
END $$;

-- (2) approval_status: cung loi regex o V5_159 (2a), go check cu thieu CONFIGURED.
DO $$
DECLARE
    c record;
    def text;
    remaining integer;
    with_configured integer;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO def
    FROM pg_constraint
    WHERE conrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
      AND contype = 'c'
      AND conname = 'taxpayer_profile_versions_approval_status_check';
    IF FOUND THEN
        IF def NOT LIKE '%approval_status%' OR def NOT LIKE '%''DRAFT''%'
           OR def NOT LIKE '%''INACTIVE''%' OR def LIKE '%''CONFIGURED''%' THEN
            RAISE EXCEPTION 'V5_160: taxpayer_profile_versions_approval_status_check has unexpected definition: %', def;
        END IF;
        ALTER TABLE accounting_schema.taxpayer_profile_versions
            DROP CONSTRAINT taxpayer_profile_versions_approval_status_check;
        RAISE NOTICE 'V5_160: dropped legacy approval_status check taxpayer_profile_versions_approval_status_check';
    END IF;

    FOR c IN
        SELECT conname, pg_get_constraintdef(oid) AS def
        FROM pg_constraint
        WHERE conrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%approval_status%'
          AND pg_get_constraintdef(oid) LIKE '%''DRAFT''%'
          AND pg_get_constraintdef(oid) LIKE '%''INACTIVE''%'
          AND pg_get_constraintdef(oid) NOT LIKE '%''CONFIGURED''%'
    LOOP
        EXECUTE format('ALTER TABLE accounting_schema.taxpayer_profile_versions DROP CONSTRAINT %I', c.conname);
        RAISE NOTICE 'V5_160: dropped legacy approval_status check % (%)', c.conname, c.def;
    END LOOP;

    SELECT pg_get_constraintdef(oid) INTO def
    FROM pg_constraint
    WHERE conrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
      AND contype = 'c'
      AND conname = 'ck_taxpayer_versions_approval_status';
    IF NOT FOUND THEN
        ALTER TABLE accounting_schema.taxpayer_profile_versions
            ADD CONSTRAINT ck_taxpayer_versions_approval_status
                CHECK (approval_status IN ('DRAFT', 'APPROVED', 'INACTIVE', 'CONFIGURED'));
    ELSIF def NOT LIKE '%approval_status%' OR def NOT LIKE '%''DRAFT''%'
          OR def NOT LIKE '%''CONFIGURED''%' THEN
        RAISE EXCEPTION 'V5_160: ck_taxpayer_versions_approval_status has unexpected definition: %', def;
    END IF;

    SELECT count(*),
           count(*) FILTER (WHERE pg_get_constraintdef(oid) LIKE '%''CONFIGURED''%')
      INTO remaining, with_configured
    FROM pg_constraint
    WHERE conrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) LIKE '%approval_status%'
      AND pg_get_constraintdef(oid) LIKE '%''DRAFT''%'
      AND pg_get_constraintdef(oid) LIKE '%''INACTIVE''%';
    IF remaining <> 1 OR with_configured <> 1 THEN
        RAISE EXCEPTION 'V5_160: expected exactly one approval_status CHECK containing CONFIGURED, found % approval_status CHECK(s), % with CONFIGURED',
            remaining, with_configured;
    END IF;
END $$;

-- (3) tax_code khong con bat buoc: bo NOT NULL, check rong thanh dang
-- "NULL hoac khong rong" (check cu btrim(tax_code) <> '' von da cho NULL
-- qua theo logic ba gia tri, nhung thay bang dang tuong minh co ten ro).
ALTER TABLE accounting_schema.taxpayer_profile_versions
    ALTER COLUMN tax_code DROP NOT NULL;

DO $$
DECLARE
    c record;
BEGIN
    FOR c IN
        SELECT conname, pg_get_constraintdef(oid) AS def
        FROM pg_constraint
        WHERE conrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%tax_code%'
          AND pg_get_constraintdef(oid) LIKE '%btrim%'
          AND conname <> 'ck_taxpayer_versions_tax_code_nonblank'
    LOOP
        EXECUTE format('ALTER TABLE accounting_schema.taxpayer_profile_versions DROP CONSTRAINT %I', c.conname);
        RAISE NOTICE 'V5_160: dropped legacy tax_code check % (%)', c.conname, c.def;
    END LOOP;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
          AND conname = 'ck_taxpayer_versions_tax_code_nonblank'
    ) THEN
        ALTER TABLE accounting_schema.taxpayer_profile_versions
            ADD CONSTRAINT ck_taxpayer_versions_tax_code_nonblank
                CHECK (tax_code IS NULL OR btrim(tax_code) <> '');
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_attribute
        WHERE attrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
          AND attname = 'tax_code'
          AND attnotnull
    ) THEN
        RAISE EXCEPTION 'V5_160: taxpayer_profile_versions.tax_code is still NOT NULL';
    END IF;
END $$;
