-- V5_142: Dot 3A Commit 1 — nen UOM 2 lop & VAT Classification dong.
-- Ke hoach da khoa: KE_HOACH_TRIEN_KHAI_DOT3A_UOM_VAT.md (Owner GO
-- 2026-12-19, nen f34ffbf / V5_141, Category + Media da on dinh).
--
-- Noi dung (additive, khong sua migration da ap, khong sua products):
--  1. units_of_measure.description (nullable) neu chua co. 22 ma seed
--     SYSTEM grandfather, khong doi khoa code, khong doi 8 unit_group.
--  2. merchant_units: don vi rieng cua tung Chuoi Kinh Doanh (Huong A),
--     UNIQUE (merchant_id, lower(code)); ma Merchant cam tien to SYS_
--     va cam trung ma SYSTEM o tang service (Commit 2a) de namespace
--     code khong mo ho trong cung Merchant.
--  3. vat_classifications + seed 6 ma anh xa enum cu qua
--     legacy_enum_code (VAT_0<->RATE_0, VAT_5<->RATE_5, VAT_8<->RATE_8,
--     VAT_10<->RATE_10, KCT, KKKNT). code/tax_treatment/rate_percent
--     bat bien sau tao (service Commit 2b); EXEMPT/NOT_DECLARED bat
--     buoc rate_percent IS NULL, tach VAT_0 TAXABLE 0.00.
--     einvoice_tax_code seed NULL, khong tu invent chuan hoa don dien tu.
--  4. uom_change_audit + vat_classification_audit append-only, ghi
--     cung transaction o Commit 2a/2b.
--  5. Seed 6 ma quyen chuan: UOM_READ/UOM_MANAGE (MERCHANT/
--     REDELEGABLE, cap GROUP_OWNER + V2_MERCHANT_OWNER backfill +
--     onboarding), SYSTEM_UOM_READ/MANAGE + SYSTEM_VAT_READ/MANAGE
--     (SYSTEM/SYSTEM_ONLY, cap SYSTEM_ADMIN). SYSTEM_UNIT_MANAGEMENT
--     legacy giu song song xuyen UAT 3A-3B-4.
--
-- Du lieu ban: Dot 3A khong dat FK/rang buoc len products.unit_code
-- hay products.vat_classification (Dot 3B moi chuyen), nen ma la
-- ngoai danh muc chi RAISE NOTICE kem so luong de Owner xu ly truoc
-- 3B, khong chan migration nay va khong tu sua du lieu that. Neu seed
-- VAT/quyen da ton tai voi metadata xung dot thi migration FAIL RO.

SET LOCAL lock_timeout = '5s';

LOCK TABLE product_schema.units_of_measure,
           authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- 1. Mo ta cho don vi he thong (additive).
ALTER TABLE product_schema.units_of_measure
    ADD COLUMN IF NOT EXISTS description text;

-- Audit du lieu that truoc khi dat nen moi: chi bao so luong.
DO $$
DECLARE
    unknown_unit_rows bigint;
    unknown_unit_codes bigint;
    unknown_vat_rows bigint;
    unknown_vat_codes bigint;
BEGIN
    SELECT count(*), count(DISTINCT upper(unit_code))
      INTO unknown_unit_rows, unknown_unit_codes
      FROM product_schema.products p
     WHERE p.unit_code IS NOT NULL AND btrim(p.unit_code) <> ''
       AND NOT EXISTS (
           SELECT 1 FROM product_schema.units_of_measure u
            WHERE u.code = upper(btrim(p.unit_code)));
    IF unknown_unit_rows > 0 THEN
        RAISE NOTICE 'V5_142 audit: % product row(s) with % unit_code value(s) outside units_of_measure; Owner must normalize before Dot 3B constraints, no data changed here',
            unknown_unit_rows, unknown_unit_codes;
    END IF;

    SELECT count(*), count(DISTINCT upper(vat_classification))
      INTO unknown_vat_rows, unknown_vat_codes
      FROM product_schema.products
     WHERE vat_classification IS NOT NULL AND btrim(vat_classification) <> ''
       AND upper(btrim(vat_classification)) NOT IN
           ('RATE_0', 'RATE_5', 'RATE_8', 'RATE_10', 'KCT', 'KKKNT',
            'VAT_0', 'VAT_5', 'VAT_8', 'VAT_10');
    IF unknown_vat_rows > 0 THEN
        RAISE NOTICE 'V5_142 audit: % product row(s) with % vat_classification value(s) outside the VAT catalogue; Owner must classify before Dot 3B constraints, no data changed here',
            unknown_vat_rows, unknown_vat_codes;
    END IF;
END $$;

-- 2. Don vi rieng cua Chuoi Kinh Doanh. merchant_id la tham chieu
-- mem, khong FK xuyen module. Code toi da 24 ky tu khi tao moi o
-- tang service (products.unit_code varchar(24) toi Dot 3B), cot 32.
CREATE TABLE product_schema.merchant_units (
    id varchar(255) PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    code varchar(32) NOT NULL
        CHECK (code ~ '^[A-Z0-9_]{1,32}$'),
    display_name varchar(120) NOT NULL,
    symbol varchar(24) NOT NULL,
    description text,
    unit_group varchar(32) NOT NULL
        CHECK (unit_group IN ('COUNT', 'PACKAGING', 'MASS', 'VOLUME',
                              'LENGTH', 'AREA', 'TIME', 'SERVICE')),
    allow_fractional boolean NOT NULL DEFAULT false,
    decimal_precision integer NOT NULL DEFAULT 0
        CHECK (decimal_precision BETWEEN 0 AND 4),
    status varchar(16) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'INACTIVE')),
    version bigint NOT NULL DEFAULT 0,
    created_by varchar(255),
    updated_by varchar(255),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_merchant_units_precision CHECK (
        allow_fractional OR decimal_precision = 0)
);

CREATE UNIQUE INDEX uk_merchant_units_merchant_code
    ON product_schema.merchant_units (merchant_id, lower(code));
CREATE INDEX idx_merchant_units_read
    ON product_schema.merchant_units (merchant_id, status, display_name);

-- 3. Phan loai thue GTGT dong. code la khoa tham chieu xuyen module
-- (Dot 3B dung vat_classification_code), unique khong phan biet
-- hoa/thuong; service chuan hoa trim().toUpperCase() truoc khi ghi.
CREATE TABLE product_schema.vat_classifications (
    id varchar(255) PRIMARY KEY,
    code varchar(32) NOT NULL
        CHECK (code ~ '^[A-Z0-9_]{1,32}$'),
    legacy_enum_code varchar(16),
    name varchar(120) NOT NULL,
    description text,
    tax_treatment varchar(16) NOT NULL
        CHECK (tax_treatment IN ('TAXABLE', 'EXEMPT', 'NOT_DECLARED')),
    rate_percent numeric(5, 2),
    einvoice_tax_code varchar(32),
    effective_from date,
    effective_to date,
    status varchar(16) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'INACTIVE')),
    version bigint NOT NULL DEFAULT 0,
    created_by varchar(255),
    updated_by varchar(255),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_vat_rate_by_treatment CHECK (
        (tax_treatment = 'TAXABLE'
            AND rate_percent IS NOT NULL
            AND rate_percent BETWEEN 0 AND 100)
        OR (tax_treatment IN ('EXEMPT', 'NOT_DECLARED')
            AND rate_percent IS NULL)),
    CONSTRAINT ck_vat_effective_window CHECK (
        effective_from IS NULL OR effective_to IS NULL
        OR effective_to >= effective_from)
);

CREATE UNIQUE INDEX uk_vat_classifications_code
    ON product_schema.vat_classifications (lower(code));
CREATE UNIQUE INDEX uk_vat_classifications_legacy
    ON product_schema.vat_classifications (legacy_enum_code)
    WHERE legacy_enum_code IS NOT NULL;
CREATE INDEX idx_vat_classifications_active
    ON product_schema.vat_classifications (status, effective_from, effective_to);

-- Seed 6 ma theo anh xa enum cu; mo ta khong tu invent can cu phap ly
-- chi tiet chua duoc Owner duyet. Idempotent theo code/legacy.
INSERT INTO product_schema.vat_classifications
    (id, code, legacy_enum_code, name, description, tax_treatment,
     rate_percent, einvoice_tax_code, status, version,
     created_by, updated_by, created_at, updated_at)
VALUES
 ('v5-142-vat-0', 'VAT_0', 'RATE_0', 'Thuế GTGT 0%',
  'Hàng hóa, dịch vụ chịu thuế suất thuế GTGT 0%.', 'TAXABLE', 0.00,
  NULL, 'ACTIVE', 0, 'V5_142_SEED', 'V5_142_SEED', now(), now()),
 ('v5-142-vat-5', 'VAT_5', 'RATE_5', 'Thuế GTGT 5%',
  'Hàng hóa, dịch vụ chịu thuế suất thuế GTGT 5%.', 'TAXABLE', 5.00,
  NULL, 'ACTIVE', 0, 'V5_142_SEED', 'V5_142_SEED', now(), now()),
 ('v5-142-vat-8', 'VAT_8', 'RATE_8', 'Thuế GTGT 8%',
  'Hàng hóa, dịch vụ chịu thuế suất thuế GTGT 8%.', 'TAXABLE', 8.00,
  NULL, 'ACTIVE', 0, 'V5_142_SEED', 'V5_142_SEED', now(), now()),
 ('v5-142-vat-10', 'VAT_10', 'RATE_10', 'Thuế GTGT 10%',
  'Hàng hóa, dịch vụ chịu thuế suất thuế GTGT 10%.', 'TAXABLE', 10.00,
  NULL, 'ACTIVE', 0, 'V5_142_SEED', 'V5_142_SEED', now(), now()),
 ('v5-142-vat-kct', 'KCT', 'KCT', 'Không chịu thuế GTGT',
  'Hàng hóa, dịch vụ không chịu thuế GTGT.', 'EXEMPT', NULL,
  NULL, 'ACTIVE', 0, 'V5_142_SEED', 'V5_142_SEED', now(), now()),
 ('v5-142-vat-kkknt', 'KKKNT', 'KKKNT', 'Không kê khai, không nộp thuế GTGT',
  'Hàng hóa, dịch vụ không kê khai, không nộp thuế GTGT.',
  'NOT_DECLARED', NULL,
  NULL, 'ACTIVE', 0, 'V5_142_SEED', 'V5_142_SEED', now(), now())
ON CONFLICT DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('VAT_0', 'RATE_0', 'TAXABLE', 0.00),
                     ('VAT_5', 'RATE_5', 'TAXABLE', 5.00),
                     ('VAT_8', 'RATE_8', 'TAXABLE', 8.00),
                     ('VAT_10', 'RATE_10', 'TAXABLE', 10.00),
                     ('KCT', 'KCT', 'EXEMPT', NULL::numeric),
                     ('KKKNT', 'KKKNT', 'NOT_DECLARED', NULL::numeric))
             AS expected(code, legacy_enum_code, tax_treatment, rate_percent)
        LEFT JOIN product_schema.vat_classifications v
               ON v.code = expected.code
        WHERE v.id IS NULL
           OR v.legacy_enum_code IS DISTINCT FROM expected.legacy_enum_code
           OR v.tax_treatment IS DISTINCT FROM expected.tax_treatment
           OR v.rate_percent IS DISTINCT FROM expected.rate_percent
    ) THEN
        RAISE EXCEPTION 'V5_142 VAT seed metadata conflict; Owner must reconcile vat_classifications before rerun';
    END IF;
END $$;

-- 4. Audit append-only (mau category_change_audit V5_137).
CREATE TABLE product_schema.uom_change_audit (
    audit_id varchar(255) PRIMARY KEY,
    actor_membership_id varchar(255),
    actor_domain varchar(16) NOT NULL
        CHECK (actor_domain IN ('SYSTEM', 'CUSTOMER')),
    context_type varchar(16),
    context_id varchar(255),
    merchant_id varchar(255),
    action varchar(32) NOT NULL
        CHECK (action IN ('CREATE', 'UPDATE', 'STATUS_CHANGE')),
    entity_code varchar(32) NOT NULL,
    source varchar(16) NOT NULL
        CHECK (source IN ('SYSTEM', 'MERCHANT')),
    reason varchar(500),
    before_state jsonb NOT NULL DEFAULT '{}',
    after_state jsonb NOT NULL DEFAULT '{}',
    correlation_id varchar(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_uom_audit_code_time
    ON product_schema.uom_change_audit (source, entity_code, created_at DESC);
CREATE INDEX idx_uom_audit_actor_time
    ON product_schema.uom_change_audit (actor_membership_id, created_at DESC);
CREATE FUNCTION product_schema.reject_uom_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'UOM audit is append-only'; END; $$;
CREATE TRIGGER uom_audit_immutable
    BEFORE UPDATE OR DELETE ON product_schema.uom_change_audit
    FOR EACH ROW EXECUTE FUNCTION product_schema.reject_uom_audit_mutation();

CREATE TABLE product_schema.vat_classification_audit (
    audit_id varchar(255) PRIMARY KEY,
    actor_membership_id varchar(255),
    actor_domain varchar(16) NOT NULL
        CHECK (actor_domain IN ('SYSTEM', 'CUSTOMER')),
    context_type varchar(16),
    context_id varchar(255),
    merchant_id varchar(255),
    action varchar(32) NOT NULL
        CHECK (action IN ('CREATE', 'UPDATE', 'STATUS_CHANGE')),
    entity_code varchar(32) NOT NULL,
    source varchar(16) NOT NULL DEFAULT 'SYSTEM'
        CHECK (source IN ('SYSTEM')),
    reason varchar(500),
    before_state jsonb NOT NULL DEFAULT '{}',
    after_state jsonb NOT NULL DEFAULT '{}',
    correlation_id varchar(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_vat_audit_code_time
    ON product_schema.vat_classification_audit (entity_code, created_at DESC);
CREATE INDEX idx_vat_audit_actor_time
    ON product_schema.vat_classification_audit (actor_membership_id, created_at DESC);
CREATE FUNCTION product_schema.reject_vat_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'VAT classification audit is append-only'; END; $$;
CREATE TRIGGER vat_audit_immutable
    BEFORE UPDATE OR DELETE ON product_schema.vat_classification_audit
    FOR EACH ROW EXECUTE FUNCTION product_schema.reject_vat_audit_mutation();

-- 5. Seed 6 ma quyen chuan Dot 3A, song song legacy qua UAT.
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-142-uom-read','UOM_READ','UOM','READ','POSADVANCE',
  'Xem đơn vị tính của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now()),
 ('v5-142-uom-manage','UOM_MANAGE','UOM','MANAGE','POSADVANCE',
  'Quản lý đơn vị tính của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now()),
 ('v5-142-system-uom-read','SYSTEM_UOM_READ','SYSTEM_UOM','READ','POSADVANCE',
  'Xem đơn vị tính hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-142-system-uom-manage','SYSTEM_UOM_MANAGE','SYSTEM_UOM','MANAGE','POSADVANCE',
  'Quản lý đơn vị tính hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-142-system-vat-read','SYSTEM_VAT_READ','SYSTEM_VAT','READ','POSADVANCE',
  'Xem phân loại thuế GTGT hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-142-system-vat-manage','SYSTEM_VAT_MANAGE','SYSTEM_VAT','MANAGE','POSADVANCE',
  'Quản lý phân loại thuế GTGT hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now())
ON CONFLICT (code) DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('UOM_READ','MERCHANT','REDELEGABLE'),
                     ('UOM_MANAGE','MERCHANT','REDELEGABLE'),
                     ('SYSTEM_UOM_READ','SYSTEM','SYSTEM_ONLY'),
                     ('SYSTEM_UOM_MANAGE','SYSTEM','SYSTEM_ONLY'),
                     ('SYSTEM_VAT_READ','SYSTEM','SYSTEM_ONLY'),
                     ('SYSTEM_VAT_MANAGE','SYSTEM','SYSTEM_ONLY'))
             AS expected(code, permission_scope, grant_classification)
        LEFT JOIN authorization_schema.permissions p ON p.code = expected.code
        WHERE p.permission_id IS NULL
           OR p.status IS DISTINCT FROM 'ACTIVE'
           OR p.permission_scope IS DISTINCT FROM expected.permission_scope
           OR p.grant_classification IS DISTINCT FROM expected.grant_classification
    ) THEN
        RAISE EXCEPTION 'V5_142 UOM/VAT permission metadata conflict';
    END IF;
END $$;

-- Grant: SYSTEM_ADMIN nhan 4 ma SYSTEM; GROUP_OWNER +
-- V2_MERCHANT_OWNER (template onboarding Chuoi Kinh Doanh doc lap)
-- nhan UOM_READ/MANAGE nen Chuoi moi co quyen ngay tu onboarding.
-- Kich hoat lai link da co (bai hoc V5_125) va assert ACTIVE.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_142_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('SYSTEM_UOM_READ', 'SYSTEM_UOM_MANAGE',
                'SYSTEM_VAT_READ', 'SYSTEM_VAT_MANAGE')
 AND p.permission_scope = 'SYSTEM' AND p.status = 'ACTIVE'
WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
  AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM'
  AND r.owner_id IS NULL AND r.status = 'ACTIVE'
  AND r.is_system_role = true
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_142_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('UOM_READ', 'UOM_MANAGE')
 AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
  AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
  AND r.initial_role = true AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

DO $$
BEGIN
    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code IN ('SYSTEM_UOM_READ', 'SYSTEM_UOM_MANAGE',
                        'SYSTEM_VAT_READ', 'SYSTEM_VAT_MANAGE')
         AND p.permission_scope = 'SYSTEM' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
          AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM'
          AND r.owner_id IS NULL AND r.status = 'ACTIVE'
          AND r.is_system_role = true) <> 4
    THEN
        RAISE EXCEPTION 'V5_142 SYSTEM_ADMIN missing active SYSTEM_UOM/SYSTEM_VAT grants';
    END IF;

    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code IN ('UOM_READ', 'UOM_MANAGE')
         AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
          AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
          AND r.initial_role = true AND r.status = 'ACTIVE') <> 4
    THEN
        RAISE EXCEPTION 'V5_142 Owner roles missing active UOM grants';
    END IF;
END $$;
