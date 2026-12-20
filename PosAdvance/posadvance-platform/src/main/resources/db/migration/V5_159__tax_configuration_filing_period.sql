-- V5_159 (TAX-UNLOCK-1): cau hinh thue truc tiep cap Chuoi Kinh Doanh,
-- khong phe duyet. Additive, khong backfill, khong sua trigger projection:
-- verify_tax_projection() (V5_17) chi kiem self-approval o nhanh
-- APPROVE/SUPERSEDE; CONFIGURE khong bi nhanh do chan va van phai khop
-- guard revision + before/after timeline nhu moi su kien khac.
-- (1) filing_period MONTHLY/QUARTERLY tren taxpayer_profile_versions;
--     phien ban cu giu NULL, ban CONFIGURED bat buoc co (CHECK).
-- (2) Noi CHECK approval_status them CONFIGURED, CHECK action them CONFIGURE
--     (tra pg_constraint theo noi dung, khong doan ten auto-generated).
-- (3) Seed TAX_PROFILE_VIEW (MERCHANT/REDELEGABLE) va TAX_PROFILE_MANAGEMENT
--     (MERCHANT/PROTECTED, delegable=false vi doi phuong phap thue la nhay
--     cam; tien le MEMBER_ROLE_MANAGE V5_133) — truoc day khong co seed SQL
--     nao cho hai ma nay. Cap ca hai cho GROUP_OWNER/V2_MERCHANT_OWNER
--     (kich hoat lai); PRESET_ACCOUNTING va PRESET_MERCHANT_MANAGER chi VIEW
--     (preset chi them khi chua co dong gan, khong kich hoi grant da thu hoi
--     thu cong). MANAGEMENT la PROTECTED nen chi owner giu, giu nguyen quy
--     uoc preset chi REDELEGABLE o V5_85.
-- Khong cap CHANGE_REQUEST/APPROVAL (duong phe duyet da dong), khong cap
-- thu ngan, khong gan role cho user.

SET LOCAL lock_timeout = '5s';

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- (1) Ky ke khai.
ALTER TABLE accounting_schema.taxpayer_profile_versions
    ADD COLUMN filing_period varchar(16)
        CONSTRAINT ck_taxpayer_versions_filing_period
        CHECK (filing_period IN ('MONTHLY', 'QUARTERLY'));

-- (2a) approval_status them CONFIGURED + CONFIGURED bat buoc filing_period.
DO $$
DECLARE c record;
BEGIN
    FOR c IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'accounting_schema.taxpayer_profile_versions'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ~ 'approval_status.*IN'
    LOOP
        EXECUTE format('ALTER TABLE accounting_schema.taxpayer_profile_versions DROP CONSTRAINT %I', c.conname);
    END LOOP;
END $$;

ALTER TABLE accounting_schema.taxpayer_profile_versions
    ADD CONSTRAINT ck_taxpayer_versions_approval_status
        CHECK (approval_status IN ('DRAFT', 'APPROVED', 'INACTIVE', 'CONFIGURED')),
    ADD CONSTRAINT ck_taxpayer_versions_configured_filing_period
        CHECK (approval_status <> 'CONFIGURED' OR filing_period IS NOT NULL);

-- (2b) action them CONFIGURE.
DO $$
DECLARE c record;
BEGIN
    FOR c IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'accounting_schema.tax_profile_decision_events'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ~ 'action.*IN'
    LOOP
        EXECUTE format('ALTER TABLE accounting_schema.tax_profile_decision_events DROP CONSTRAINT %I', c.conname);
    END LOOP;
END $$;

ALTER TABLE accounting_schema.tax_profile_decision_events
    ADD CONSTRAINT ck_tax_decision_events_action
        CHECK (action IN ('SUBMIT', 'APPROVE', 'REJECT', 'SUPERSEDE', 'REVOKE', 'CONFIGURE'));

-- (3) Seed/normalize hai ma quyen cau hinh thue (mau V5_158).
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, description, service_code,
     permission_scope, delegable, grant_classification, status,
     created_at, updated_at)
VALUES
    ('contract-tax_profile_view', 'TAX_PROFILE_VIEW', 'TAX_PROFILE', 'VIEW',
     'Xem cấu hình thuế của Chuỗi Kinh Doanh', 'POSADVANCE',
     'MERCHANT', true, 'REDELEGABLE', 'ACTIVE', now(), now()),
    ('contract-tax_profile_management', 'TAX_PROFILE_MANAGEMENT', 'TAX_PROFILE', 'MANAGEMENT',
     'Cấu hình phương pháp tính thuế và kỳ kê khai của Chuỗi Kinh Doanh', 'POSADVANCE',
     'MERCHANT', false, 'PROTECTED', 'ACTIVE', now(), now())
ON CONFLICT (code) DO UPDATE
SET permission_scope = EXCLUDED.permission_scope,
    delegable = EXCLUDED.delegable,
    grant_classification = EXCLUDED.grant_classification,
    status = 'ACTIVE',
    updated_at = now();

-- Owner: cap ca hai + kich hoat lai.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_159_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('TAX_PROFILE_VIEW', 'TAX_PROFILE_MANAGEMENT')
WHERE r.merchant_id IS NULL
  AND r.status = 'ACTIVE'
  AND r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER')
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

-- Preset: ke toan va quan ly Chuoi chi VIEW. Chi them khi chua co dong gan
-- (khong kich hoat lai grant da thu hoi thu cong).
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_159_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON r.code IN ('PRESET_ACCOUNTING', 'PRESET_MERCHANT_MANAGER')
 AND p.code = 'TAX_PROFILE_VIEW'
WHERE r.merchant_id IS NULL
  AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO NOTHING;

DO $$
DECLARE
    owner_grants integer;
    accounting_view integer;
    manager_view integer;
BEGIN
    SELECT count(*) INTO owner_grants
    FROM authorization_schema.business_roles r
    JOIN authorization_schema.role_permissions_assignment a
      ON a.role_id = r.role_id AND a.active
    JOIN authorization_schema.permissions p
      ON p.permission_id = a.permission_id
     AND p.code IN ('TAX_PROFILE_VIEW', 'TAX_PROFILE_MANAGEMENT')
    WHERE r.merchant_id IS NULL
      AND r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER');

    SELECT count(*) INTO accounting_view
    FROM authorization_schema.business_roles r
    JOIN authorization_schema.role_permissions_assignment a
      ON a.role_id = r.role_id AND a.active
    JOIN authorization_schema.permissions p
      ON p.permission_id = a.permission_id AND p.code = 'TAX_PROFILE_VIEW'
    WHERE r.merchant_id IS NULL AND r.code = 'PRESET_ACCOUNTING';

    SELECT count(*) INTO manager_view
    FROM authorization_schema.business_roles r
    JOIN authorization_schema.role_permissions_assignment a
      ON a.role_id = r.role_id AND a.active
    JOIN authorization_schema.permissions p
      ON p.permission_id = a.permission_id
     AND p.code = 'TAX_PROFILE_VIEW'
    WHERE r.merchant_id IS NULL AND r.code = 'PRESET_MERCHANT_MANAGER';

    RAISE NOTICE 'V5_159 TAX_PROFILE_VIEW/MANAGEMENT: owner grants=% (ky vong 4), PRESET_ACCOUNTING VIEW=% (ky vong 1), PRESET_MERCHANT_MANAGER VIEW=% (ky vong 1; thap hon neu grant preset da bi thu hoi thu cong truoc do)',
        owner_grants, accounting_view, manager_view;
END $$;
