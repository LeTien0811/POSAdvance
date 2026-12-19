-- V5_143: Dot 3B Commit 1 — hop nhat Product mot bang (DEC-PROD-01,
-- hieu luc 2026-12-19, Owner UAT Dot 3A full pass + GO 2026-12-19,
-- nen muse/system-roles-catalogue @ 4614871, migration truoc V5_142).
--
-- Noi dung (expand/backfill, chua DROP bang/cot cu, endpoint cu van chay):
--  1. products: cot tam initial_product_flag BOOLEAN (cot goc
--     initial_product van la String tham chieu nguon o dau migration),
--     template_code/business_activity_code/image_url/base_uom_code/
--     vat_classification_code; unit_code DROP NOT NULL, go FK tren
--     products.unit_code + selling_unit_code (conversions + selling
--     unit prices) neu co, ra/go unique don cot cu tren sku/barcode.
--  2. Hop nhat product_templates -> products TRUOC: khử trung voi mau
--     SYSTEM san co trong products theo (lower(name), category_id qua
--     ProductCategoryAssignment), ban thang uu tien co adopt that roi
--     updated_at gan nhat; bang anh xa tam template_id ->
--     winning_product_id; tao ProductCategoryAssignment tu
--     product_templates.category_id cho mau chuyen sang (khong ghi de
--     assignment canonical san co; xung dot Category dem NOTICE).
--     Mau SYSTEM san co khong khop template nao: gan co mau + ma
--     LEGACY-<hash> grandfather (dem NOTICE), tien to SYS_ chi enforce
--     o Service khi tao moi, khong dat trong DB CHECK.
--  3. Backfill merchant_product_assignment.source_product_id tu
--     product_template_adoptions (qua anh xa ban thang) va tu
--     products.initial_product String; xong moi DROP cot String va
--     RENAME initial_product_flag thanh initial_product BOOLEAN.
--  4. base_uom_code tu unit_code, vat_classification_code tu enum cu
--     qua vat_classifications.legacy_enum_code/code; SKU sang
--     assignment, barcode sang dong base; sinh dong base bang
--     ON CONFLICT (merchant_id, product_id, selling_unit_code)
--     DO UPDATE (unique hien huu V5_72), chuan hoa is_base/factor=1/
--     mac dinh ban-nhap; go ck_puc_diff_unit (dong base selling=base).
--  5. store_product_selling_settings: merchant_product_id xac minh
--     qua caller hien huu chua product_id (merchant_products PK la
--     product_id, khong co cot id) hoac assignment_id; anh xa
--     assignment_id -> product_id, doi ten cot thanh product_id,
--     chuan hoa khoa UUID -> varchar, them pos_visible/display_order/
--     local_note/version. Trung khoa sau anh xa: RAISE EXCEPTION kem
--     so luong (khong tu xoa du lieu), dong mo coi giu nguyen + NOTICE.
--  6. product_change_audit append-only; STORE_PRODUCT_OVERRIDE da
--     seed tu V5_13 (STORE/REDELEGABLE tu V5_83): chuan hoa mo ta,
--     grant GROUP_OWNER + V2_MERCHANT_OWNER backfill/onboarding.
--
-- Du lieu ban (SKU/barcode trung, thieu base_uom/vat/kind, assignment
-- trung, factor < 1, adopt trung): chi RAISE NOTICE kem so luong va
-- DUNG phan rang buoc lien quan, khong auto-repair, khong gan mac
-- dinh bia. DB sach dat du CHECK/partial unique theo ke hoach.

-- Luu y van hanh: entity 3B (sku/source_product_id/version tren
-- merchant_product_assignment, cot moi products/conversions/store
-- settings, product_change_audit) chi khop DB sau khi Flyway chay
-- migration nay. PgTest tat Flyway (spring.flyway.enabled=false) va
-- validate schema tren DB QA, nen phai sao luu DB + restart Core cho
-- Flyway chay V5_143/V5_144 TRUOC khi chay mvn test; chay test truoc
-- se loi missing column [sku] du code dung. ADD COLUMN/CREATE o muc
-- 1 va 6 dung IF NOT EXISTS de DB da co mot phan cot (fresh DB lech)
-- khong chan migration; phan backfill/rename van chi chay mot lan.

SET LOCAL lock_timeout = '5s';

LOCK TABLE product_schema.products,
           product_schema.product_templates,
           product_schema.product_template_adoptions,
           product_schema.merchant_product_assignment,
           product_schema.product_unit_conversions,
           catalog_schema.store_product_selling_settings,
           category_schema.merchant_categories_assignment,
           authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- 1. Cot moi (additive). initial_product_flag la cot tam: chua ghi
-- boolean vao initial_product goc vi cot do van la String.
ALTER TABLE product_schema.products
    ADD COLUMN IF NOT EXISTS initial_product_flag boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS template_code varchar(64),
    ADD COLUMN IF NOT EXISTS business_activity_code varchar(64),
    ADD COLUMN IF NOT EXISTS image_url varchar(1024),
    ADD COLUMN IF NOT EXISTS base_uom_code varchar(32),
    ADD COLUMN IF NOT EXISTS vat_classification_code varchar(32);
ALTER TABLE product_schema.products
    ALTER COLUMN unit_code DROP NOT NULL;

ALTER TABLE product_schema.merchant_product_assignment
    ADD COLUMN IF NOT EXISTS source_product_id varchar(255),
    ADD COLUMN IF NOT EXISTS sku varchar(64),
    ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

ALTER TABLE product_schema.product_unit_conversions
    ADD COLUMN IF NOT EXISTS is_base boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS barcode varchar(64),
    ADD COLUMN IF NOT EXISTS is_default_selling boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS is_default_purchasing boolean NOT NULL DEFAULT false;

ALTER TABLE catalog_schema.store_product_selling_settings
    ADD COLUMN IF NOT EXISTS pos_visible boolean NOT NULL DEFAULT true,
    ADD COLUMN IF NOT EXISTS display_order integer,
    ADD COLUMN IF NOT EXISTS local_note varchar(500),
    ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

-- Go FK chan don vi rieng cua Merchant (chi FK toi units_of_measure
-- tren dung cac cot nay; ghi NOTICE tung FK da go).
DO $$
DECLARE
    fk record;
BEGIN
    FOR fk IN
        SELECT c.conname, n.nspname AS schema_name, t.relname AS table_name,
               a.attname AS column_name
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        JOIN pg_class rt ON rt.oid = c.confrelid
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = c.conkey[1]
        WHERE c.contype = 'f'
          AND rt.relname = 'units_of_measure'
          AND ((n.nspname = 'product_schema' AND t.relname = 'products'
                AND a.attname = 'unit_code')
            OR (n.nspname = 'product_schema'
                AND t.relname = 'product_unit_conversions'
                AND a.attname = 'selling_unit_code')
            OR (n.nspname = 'catalog_schema'
                AND t.relname = 'product_selling_unit_prices'
                AND a.attname = 'selling_unit_code'))
    LOOP
        EXECUTE format('ALTER TABLE %I.%I DROP CONSTRAINT %I',
                       fk.schema_name, fk.table_name, fk.conname);
        RAISE NOTICE 'V5_143 dropped FK % on %.% (%) -> units_of_measure',
            fk.conname, fk.schema_name, fk.table_name, fk.column_name;
    END LOOP;
END $$;

-- Ra unique don cot cu tren products.sku/barcode (chan backfill mau
-- khong SKU/barcode): go neu co, unique theo Merchant dat o assignment/
-- dong quy doi phia duoi khi du lieu sach.
DO $$
DECLARE
    uq record;
BEGIN
    FOR uq IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = c.conkey[1]
        WHERE c.contype = 'u' AND array_length(c.conkey, 1) = 1
          AND n.nspname = 'product_schema' AND t.relname = 'products'
          AND a.attname IN ('sku', 'barcode')
    LOOP
        EXECUTE format('ALTER TABLE product_schema.products DROP CONSTRAINT %I',
                       uq.conname);
        RAISE NOTICE 'V5_143 dropped legacy unique % on products sku/barcode',
            uq.conname;
    END LOOP;
END $$;

-- Dong base co selling_unit_code = base_unit_code nen bo check khac
-- don vi cua V5_72; Service van chan tao dong phu trung base.
ALTER TABLE product_schema.product_unit_conversions
    DROP CONSTRAINT IF EXISTS ck_puc_diff_unit;

-- 2. Hop nhat product_templates -> products, tao anh xa ban thang.
CREATE TEMP TABLE tmp_v5143_template_map (
    template_id varchar(255) PRIMARY KEY,
    winning_product_id varchar(255) NOT NULL,
    deduped boolean NOT NULL
) ON COMMIT DROP;

-- Ung vien khop: mau SYSTEM san co (khong assignment) cung ten va
-- cung Category canonical voi template.
CREATE TEMP TABLE tmp_v5143_match ON COMMIT DROP AS
SELECT template_id, product_id
FROM (
    SELECT t.template_id, p.product_id,
           row_number() OVER (
               PARTITION BY t.template_id
               ORDER BY (EXISTS (SELECT 1 FROM product_schema.products copy_p
                                  WHERE copy_p.initial_product = p.product_id)) DESC,
                        p.updated_at DESC, p.product_id ASC) AS rn_template,
           row_number() OVER (
               PARTITION BY p.product_id
               ORDER BY (t.template_code LIKE 'SYS\_%') DESC,
                        t.updated_at DESC, t.template_id ASC) AS rn_product
    FROM product_schema.product_templates t
    JOIN product_schema.products p
      ON lower(btrim(p.name)) = lower(btrim(t.name))
     AND NOT EXISTS (SELECT 1
                     FROM product_schema.merchant_product_assignment mpa
                     WHERE mpa.product_id = p.product_id)
    JOIN category_schema.merchant_categories_assignment ca
      ON ca.product_id = p.product_id AND ca.category_id = t.category_id
) ranked
WHERE rn_template = 1 AND rn_product = 1;

INSERT INTO tmp_v5143_template_map (template_id, winning_product_id, deduped)
SELECT template_id, product_id, true FROM tmp_v5143_match;

-- Ban thang san co nhan metadata template (khong ghi de gia tri da co).
UPDATE product_schema.products p
SET initial_product_flag = true,
    template_code = t.template_code,
    business_activity_code = COALESCE(p.business_activity_code,
                                      t.business_activity_code),
    image_url = COALESCE(p.image_url, t.image_url)
FROM tmp_v5143_match m
JOIN product_schema.product_templates t ON t.template_id = m.template_id
WHERE p.product_id = m.product_id;

-- Va cham product_id = template_id voi san pham khong khop la du lieu
-- hong: dung ro rang thay vi anh xa sai ban thang.
DO $$
DECLARE
    collisions bigint;
BEGIN
    SELECT count(*) INTO collisions
    FROM product_schema.product_templates t
    JOIN product_schema.products p ON p.product_id = t.template_id
    WHERE NOT EXISTS (SELECT 1 FROM tmp_v5143_template_map m
                      WHERE m.template_id = t.template_id);
    IF collisions > 0 THEN
        RAISE EXCEPTION 'V5_143 % template_id(s) collide with unrelated products.product_id; Owner must reconcile before rerun',
            collisions;
    END IF;
END $$;

-- Template chua khop: chen mau moi, product_id = template_id de
-- adopt cu/endpoint cu truy vet duoc; PUBLISHED -> ACTIVE.
INSERT INTO product_schema.products
    (product_id, name, description, sku, barcode, unit_code, status,
     vat_classification, product_kind, initial_product,
     initial_product_flag, template_code, business_activity_code,
     image_url, created_at, updated_at, version)
SELECT t.template_id, t.name, NULL, NULL, NULL, NULL,
       CASE WHEN t.status = 'PUBLISHED' THEN 'ACTIVE' ELSE 'INACTIVE' END,
       NULL, NULL, NULL, true, t.template_code,
       t.business_activity_code, t.image_url,
       t.created_at, t.updated_at, 0
FROM product_schema.product_templates t
WHERE NOT EXISTS (SELECT 1 FROM tmp_v5143_template_map m
                  WHERE m.template_id = t.template_id)
ON CONFLICT (product_id) DO NOTHING;

INSERT INTO tmp_v5143_template_map (template_id, winning_product_id, deduped)
SELECT t.template_id, t.template_id, false
FROM product_schema.product_templates t
WHERE NOT EXISTS (SELECT 1 FROM tmp_v5143_template_map m
                  WHERE m.template_id = t.template_id);

-- Mau SYSTEM san co con lai (khong assignment, ACTIVE hoac duoc ban
-- sao tham chieu lam nguon): gan co mau, ma LEGACY grandfather.
DO $$
DECLARE
    legacy_templates bigint;
BEGIN
    UPDATE product_schema.products p
    SET initial_product_flag = true,
        template_code = COALESCE(p.template_code,
                                 'LEGACY-' || substr(md5(p.product_id), 1, 12))
    WHERE NOT p.initial_product_flag
      AND NOT EXISTS (SELECT 1
                      FROM product_schema.merchant_product_assignment mpa
                      WHERE mpa.product_id = p.product_id)
      AND (p.status = 'ACTIVE'
           OR EXISTS (SELECT 1 FROM product_schema.products copy_p
                      WHERE copy_p.initial_product = p.product_id));
    GET DIAGNOSTICS legacy_templates = ROW_COUNT;
    IF legacy_templates > 0 THEN
        RAISE NOTICE 'V5_143 % existing SYSTEM product(s) flagged as template with grandfathered LEGACY- template_code (no product_templates match)',
            legacy_templates;
    END IF;
END $$;

-- ProductCategoryAssignment tu category_id cua template cho ban thang
-- chua co assignment canonical; xung dot Category dem NOTICE.
DO $$
DECLARE
    created_assignments bigint;
    category_conflicts bigint;
BEGIN
    SELECT count(*) INTO category_conflicts
    FROM tmp_v5143_template_map m
    JOIN product_schema.product_templates t ON t.template_id = m.template_id
    JOIN category_schema.merchant_categories_assignment ca
      ON ca.product_id = m.winning_product_id
     AND ca.category_id <> t.category_id;
    IF category_conflicts > 0 THEN
        RAISE NOTICE 'V5_143 % merged template(s) keep existing canonical Category different from product_templates.category_id; Owner reconcile',
            category_conflicts;
    END IF;

    INSERT INTO category_schema.merchant_categories_assignment
        (merchant_categories_assignment_id, product_categories_assignment_id,
         merchant_id, product_id, category_id, created_by_id, updated_by_id,
         created_at, updated_at)
    SELECT gen_random_uuid()::text, gen_random_uuid()::text,
           NULL, m.winning_product_id, t.category_id,
           'V5_143_SEED', 'V5_143_SEED', now(), now()
    FROM tmp_v5143_template_map m
    JOIN product_schema.product_templates t ON t.template_id = m.template_id
    WHERE NOT EXISTS (SELECT 1
                      FROM category_schema.merchant_categories_assignment ca
                      WHERE ca.product_id = m.winning_product_id);
    GET DIAGNOSTICS created_assignments = ROW_COUNT;
    RAISE NOTICE 'V5_143 template merge: % template(s), % deduped to existing SYSTEM product, % category assignment(s) created',
        (SELECT count(*) FROM tmp_v5143_template_map),
        (SELECT count(*) FROM tmp_v5143_template_map WHERE deduped),
        created_assignments;
END $$;

-- 3. Backfill source_product_id: adopt template truoc (anh xa ban
-- thang), roi initial_product String cua ban sao.
DO $$
DECLARE
    from_adoptions bigint;
    from_initial bigint;
    orphan_initial bigint;
BEGIN
    UPDATE product_schema.merchant_product_assignment mpa
    SET source_product_id = m.winning_product_id
    FROM product_schema.product_template_adoptions pta
    JOIN tmp_v5143_template_map m ON m.template_id = pta.template_id
    WHERE mpa.merchant_id = pta.merchant_id
      AND mpa.product_id = pta.product_id
      AND mpa.source_product_id IS NULL;
    GET DIAGNOSTICS from_adoptions = ROW_COUNT;

    UPDATE product_schema.merchant_product_assignment mpa
    SET source_product_id = COALESCE(
            (SELECT m.winning_product_id FROM tmp_v5143_template_map m
             WHERE m.template_id = p.initial_product),
            p.initial_product)
    FROM product_schema.products p
    WHERE mpa.product_id = p.product_id
      AND mpa.source_product_id IS NULL
      AND p.initial_product IS NOT NULL AND btrim(p.initial_product) <> ''
      AND (EXISTS (SELECT 1 FROM product_schema.products src
                   WHERE src.product_id = p.initial_product)
           OR EXISTS (SELECT 1 FROM tmp_v5143_template_map m
                      WHERE m.template_id = p.initial_product));
    GET DIAGNOSTICS from_initial = ROW_COUNT;

    SELECT count(*) INTO orphan_initial
    FROM product_schema.products p
    WHERE p.initial_product IS NOT NULL AND btrim(p.initial_product) <> ''
      AND NOT EXISTS (SELECT 1 FROM product_schema.products src
                      WHERE src.product_id = p.initial_product)
      AND NOT EXISTS (SELECT 1 FROM tmp_v5143_template_map m
                      WHERE m.template_id = p.initial_product);
    RAISE NOTICE 'V5_143 source_product_id backfill: % from product_template_adoptions, % from initial_product String, % orphan initial_product reference(s) left unmapped',
        from_adoptions, from_initial, orphan_initial;
END $$;

-- Backfill xong moi chuyen cot: DROP String cu, RENAME cot tam.
ALTER TABLE product_schema.products DROP COLUMN initial_product;
ALTER TABLE product_schema.products
    RENAME COLUMN initial_product_flag TO initial_product;

-- 4. base_uom_code / vat_classification_code / SKU / barcode / base row.
UPDATE product_schema.products
SET base_uom_code = upper(btrim(unit_code))
WHERE unit_code IS NOT NULL AND btrim(unit_code) <> '';

UPDATE product_schema.products p
SET vat_classification_code = v.code
FROM product_schema.vat_classifications v
WHERE p.vat_classification IS NOT NULL
  AND (upper(btrim(p.vat_classification)) = upper(v.code)
       OR upper(btrim(p.vat_classification)) = upper(v.legacy_enum_code));

UPDATE product_schema.merchant_product_assignment mpa
SET sku = NULLIF(btrim(p.sku), '')
FROM product_schema.products p
WHERE p.product_id = mpa.product_id AND mpa.sku IS NULL;

DO $$
DECLARE
    unknown_vat bigint;
    dup_sku_groups bigint;
    dup_barcode_groups bigint;
    base_rows bigint;
BEGIN
    SELECT count(*) INTO unknown_vat
    FROM product_schema.products
    WHERE vat_classification IS NOT NULL AND btrim(vat_classification) <> ''
      AND vat_classification_code IS NULL;
    IF unknown_vat > 0 THEN
        RAISE NOTICE 'V5_143 % product row(s) with vat_classification outside vat_classifications; vat_classification_code left NULL, Owner classify',
            unknown_vat;
    END IF;

    SELECT count(*) INTO dup_sku_groups FROM (
        SELECT 1 FROM product_schema.merchant_product_assignment
        WHERE sku IS NOT NULL
        GROUP BY merchant_id, lower(sku) HAVING count(*) > 1) d;
    IF dup_sku_groups > 0 THEN
        RAISE NOTICE 'V5_143 % duplicate SKU group(s) within Merchant; SKU unique constraint skipped',
            dup_sku_groups;
    END IF;

    SELECT count(*) INTO dup_barcode_groups FROM (
        SELECT 1 FROM product_schema.products p
        JOIN product_schema.merchant_product_assignment mpa
          ON mpa.product_id = p.product_id
        WHERE p.barcode IS NOT NULL AND btrim(p.barcode) <> ''
        GROUP BY mpa.merchant_id, lower(btrim(p.barcode))
        HAVING count(*) > 1) d;
    IF dup_barcode_groups > 0 THEN
        RAISE NOTICE 'V5_143 % duplicate barcode group(s) within Merchant; duplicate barcodes not copied to base rows, barcode unique constraint skipped if still dirty',
            dup_barcode_groups;
    END IF;

    -- Dong base cho san pham Merchant co base_uom_code; barcode chi
    -- chep khi duy nhat trong Merchant. ON CONFLICT chuan hoa dong
    -- tu quy doi san co thanh dong base, khong nhan doi.
    INSERT INTO product_schema.product_unit_conversions
        (id, merchant_id, product_id, selling_unit_code, base_unit_code,
         conversion_factor, conversion_source, status, version,
         created_by, updated_by, created_at, updated_at,
         is_base, barcode, is_default_selling, is_default_purchasing)
    SELECT gen_random_uuid(), mpa.merchant_id, p.product_id,
           p.base_uom_code, p.base_uom_code, 1, 'MERCHANT_PACKAGING',
           'ACTIVE', 0, 'V5_143_SEED', 'V5_143_SEED', now(), now(),
           true,
           CASE WHEN NULLIF(btrim(p.barcode), '') IS NOT NULL
                     AND NOT EXISTS (
                         SELECT 1 FROM product_schema.products p2
                         JOIN product_schema.merchant_product_assignment mpa2
                           ON mpa2.product_id = p2.product_id
                          AND mpa2.merchant_id = mpa.merchant_id
                         WHERE p2.product_id <> p.product_id
                           AND lower(btrim(p2.barcode))
                               = lower(btrim(p.barcode)))
                THEN btrim(p.barcode) END,
           false, false
    FROM product_schema.products p
    JOIN product_schema.merchant_product_assignment mpa
      ON mpa.product_id = p.product_id
    WHERE NOT p.initial_product AND p.base_uom_code IS NOT NULL
    ON CONFLICT (merchant_id, product_id, selling_unit_code) DO UPDATE
    SET is_base = true,
        base_unit_code = EXCLUDED.base_unit_code,
        conversion_factor = 1,
        status = 'ACTIVE',
        barcode = COALESCE(product_schema.product_unit_conversions.barcode,
                           EXCLUDED.barcode),
        updated_by = 'V5_143_SEED',
        updated_at = now();
    GET DIAGNOSTICS base_rows = ROW_COUNT;
    RAISE NOTICE 'V5_143 base conversion row(s) inserted/normalized: %', base_rows;

    -- Mac dinh ban/nhap: san pham chua co mac dinh ACTIVE thi dong
    -- base la mac dinh (dung mot moi loai do partial unique + Service).
    UPDATE product_schema.product_unit_conversions c
    SET is_default_selling = true
    WHERE c.is_base AND c.status = 'ACTIVE'
      AND NOT EXISTS (SELECT 1 FROM product_schema.product_unit_conversions d
                      WHERE d.product_id = c.product_id
                        AND d.status = 'ACTIVE' AND d.is_default_selling);
    UPDATE product_schema.product_unit_conversions c
    SET is_default_purchasing = true
    WHERE c.is_base AND c.status = 'ACTIVE'
      AND NOT EXISTS (SELECT 1 FROM product_schema.product_unit_conversions d
                      WHERE d.product_id = c.product_id
                        AND d.status = 'ACTIVE' AND d.is_default_purchasing);
END $$;

-- 5. Store setting: anh xa merchant_product_id -> product_id roi cast.
DO $$
DECLARE
    from_assignment bigint;
    orphan_rows bigint;
    duplicate_keys bigint;
BEGIN
    -- Dong chua assignment_id (UUID cua merchant_product_assignment)
    -- anh xa sang product_id; dong chua product_id giu nguyen.
    UPDATE catalog_schema.store_product_selling_settings s
    SET merchant_product_id = mpa.product_id::uuid
    FROM product_schema.merchant_product_assignment mpa
    WHERE mpa.merchant_product_assignment_id = s.merchant_product_id::text
      AND NOT EXISTS (SELECT 1 FROM product_schema.products p
                      WHERE p.product_id = s.merchant_product_id::text);
    GET DIAGNOSTICS from_assignment = ROW_COUNT;

    SELECT count(*) INTO orphan_rows
    FROM catalog_schema.store_product_selling_settings s
    WHERE NOT EXISTS (SELECT 1 FROM product_schema.products p
                      WHERE p.product_id = s.merchant_product_id::text);
    IF orphan_rows > 0 THEN
        RAISE NOTICE 'V5_143 % store setting row(s) reference unknown product; kept as-is after varchar cast, Owner reconcile',
            orphan_rows;
    END IF;

    SELECT count(*) INTO duplicate_keys FROM (
        SELECT 1 FROM catalog_schema.store_product_selling_settings
        GROUP BY merchant_id, store_id, merchant_product_id
        HAVING count(*) > 1) d;
    IF duplicate_keys > 0 THEN
        RAISE EXCEPTION 'V5_143 % duplicate store setting key(s) after assignment->product mapping; Owner must reconcile before rerun, no data auto-deleted',
            duplicate_keys;
    END IF;
    RAISE NOTICE 'V5_143 store settings mapped from assignment_id: %', from_assignment;
END $$;

ALTER TABLE catalog_schema.store_product_selling_settings
    DROP CONSTRAINT store_product_selling_settings_pkey;
ALTER TABLE catalog_schema.store_product_selling_settings
    RENAME COLUMN merchant_product_id TO product_id;
ALTER TABLE catalog_schema.store_product_selling_settings
    ALTER COLUMN merchant_id TYPE varchar(255) USING merchant_id::text,
    ALTER COLUMN store_id TYPE varchar(255) USING store_id::text,
    ALTER COLUMN product_id TYPE varchar(255) USING product_id::text,
    ALTER COLUMN updated_by_membership_id TYPE varchar(255)
        USING updated_by_membership_id::text;
ALTER TABLE catalog_schema.store_product_selling_settings
    ADD CONSTRAINT store_product_selling_settings_pkey
        PRIMARY KEY (merchant_id, store_id, product_id);

-- 6. Audit append-only (mau category/uom audit).
CREATE TABLE IF NOT EXISTS product_schema.product_change_audit (
    audit_id varchar(255) PRIMARY KEY,
    product_id varchar(255) NOT NULL,
    merchant_id varchar(255),
    actor_membership_id varchar(255),
    actor_domain varchar(16) NOT NULL
        CHECK (actor_domain IN ('SYSTEM', 'CUSTOMER')),
    context_type varchar(16),
    context_id varchar(255),
    action varchar(32) NOT NULL
        CHECK (action IN ('CREATE', 'ADOPT', 'UPDATE', 'STATUS',
                          'UOM_CREATE', 'UOM_UPDATE', 'UOM_STATUS',
                          'STORE_SETTING', 'IMAGE')),
    reason varchar(500),
    before_state jsonb NOT NULL DEFAULT '{}',
    after_state jsonb NOT NULL DEFAULT '{}',
    correlation_id varchar(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_product_audit_product_time
    ON product_schema.product_change_audit (product_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_product_audit_actor_time
    ON product_schema.product_change_audit (actor_membership_id, created_at DESC);
CREATE OR REPLACE FUNCTION product_schema.reject_product_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Product audit is append-only'; END; $$;
DROP TRIGGER IF EXISTS product_audit_immutable ON product_schema.product_change_audit;
CREATE TRIGGER product_audit_immutable
    BEFORE UPDATE OR DELETE ON product_schema.product_change_audit
    FOR EACH ROW EXECUTE FUNCTION product_schema.reject_product_audit_mutation();

-- 7. Rang buoc: chi dat phan du lieu sach, ban thi NOTICE + dung.
DO $$
DECLARE
    dirty bigint;
BEGIN
    -- CHECK hinh dang mot bang dung dang ke hoach (SYS_ chi o Service).
    SELECT count(*) INTO dirty FROM product_schema.products
    WHERE NOT ((initial_product = true AND template_code IS NOT NULL)
            OR (initial_product = false AND template_code IS NULL
                AND base_uom_code IS NOT NULL
                AND vat_classification_code IS NOT NULL
                AND product_kind IS NOT NULL));
    IF dirty = 0 THEN
        ALTER TABLE product_schema.products
            ADD CONSTRAINT ck_products_initial_product_shape
            CHECK ((initial_product = true AND template_code IS NOT NULL)
                OR (initial_product = false AND template_code IS NULL
                    AND base_uom_code IS NOT NULL
                    AND vat_classification_code IS NOT NULL
                    AND product_kind IS NOT NULL));
    ELSE
        RAISE NOTICE 'V5_143 % product row(s) violate one-table shape (template missing template_code or Merchant product missing base_uom/vat/kind); ck_products_initial_product_shape skipped, Owner classify',
            dirty;
    END IF;

    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.products
        WHERE initial_product AND template_code IS NOT NULL
        GROUP BY lower(template_code) HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_products_template_code
            ON product_schema.products (lower(template_code))
            WHERE initial_product;
    ELSE
        RAISE NOTICE 'V5_143 % duplicate template_code group(s); uk_products_template_code skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.merchant_product_assignment
        GROUP BY product_id HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_mpa_product_id
            ON product_schema.merchant_product_assignment (product_id);
    ELSE
        RAISE NOTICE 'V5_143 % product(s) with multiple assignments; uk_mpa_product_id skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.merchant_product_assignment
        WHERE source_product_id IS NOT NULL
        GROUP BY merchant_id, source_product_id HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_mpa_merchant_source
            ON product_schema.merchant_product_assignment
                (merchant_id, source_product_id)
            WHERE source_product_id IS NOT NULL;
    ELSE
        RAISE NOTICE 'V5_143 % duplicate adopt group(s) (merchant, source); uk_mpa_merchant_source skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.merchant_product_assignment
        WHERE sku IS NOT NULL
        GROUP BY merchant_id, lower(sku) HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_mpa_merchant_sku
            ON product_schema.merchant_product_assignment
                (merchant_id, lower(sku)) WHERE sku IS NOT NULL;
    ELSE
        RAISE NOTICE 'V5_143 % duplicate SKU group(s); uk_mpa_merchant_sku skipped', dirty;
    END IF;

    -- Dong quy doi: toi da mot base/mac dinh moi san pham, barcode
    -- duy nhat theo Merchant tren dong ACTIVE, factor >= 1, dong
    -- INACTIVE khong giu co base/mac dinh.
    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.product_unit_conversions
        WHERE is_base GROUP BY product_id HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_puc_one_base
            ON product_schema.product_unit_conversions (product_id)
            WHERE is_base;
    ELSE
        RAISE NOTICE 'V5_143 % product(s) with multiple base rows; uk_puc_one_base skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.product_unit_conversions
        WHERE is_default_selling GROUP BY product_id HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_puc_one_default_selling
            ON product_schema.product_unit_conversions (product_id)
            WHERE is_default_selling;
    ELSE
        RAISE NOTICE 'V5_143 % product(s) with multiple default-selling rows; uk_puc_one_default_selling skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.product_unit_conversions
        WHERE is_default_purchasing GROUP BY product_id HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_puc_one_default_purchasing
            ON product_schema.product_unit_conversions (product_id)
            WHERE is_default_purchasing;
    ELSE
        RAISE NOTICE 'V5_143 % product(s) with multiple default-purchasing rows; uk_puc_one_default_purchasing skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty FROM (
        SELECT 1 FROM product_schema.product_unit_conversions
        WHERE barcode IS NOT NULL AND status = 'ACTIVE'
        GROUP BY merchant_id, lower(barcode) HAVING count(*) > 1) d;
    IF dirty = 0 THEN
        CREATE UNIQUE INDEX uk_puc_merchant_barcode
            ON product_schema.product_unit_conversions
                (merchant_id, lower(barcode))
            WHERE barcode IS NOT NULL AND status = 'ACTIVE';
    ELSE
        RAISE NOTICE 'V5_143 % duplicate conversion barcode group(s); uk_puc_merchant_barcode skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty
    FROM product_schema.product_unit_conversions
    WHERE status <> 'ACTIVE'
      AND (is_base OR is_default_selling OR is_default_purchasing);
    IF dirty = 0 THEN
        ALTER TABLE product_schema.product_unit_conversions
            ADD CONSTRAINT ck_puc_inactive_no_flags
            CHECK (status = 'ACTIVE'
                   OR (NOT is_base AND NOT is_default_selling
                       AND NOT is_default_purchasing));
    ELSE
        RAISE NOTICE 'V5_143 % INACTIVE conversion row(s) keep base/default flags; ck_puc_inactive_no_flags skipped', dirty;
    END IF;

    SELECT count(*) INTO dirty
    FROM product_schema.product_unit_conversions
    WHERE conversion_factor < 1;
    IF dirty = 0 THEN
        ALTER TABLE product_schema.product_unit_conversions
            ADD CONSTRAINT ck_puc_factor_min_one
            CHECK (conversion_factor >= 1);
    ELSE
        RAISE NOTICE 'V5_143 % conversion row(s) with factor < 1 (base must be smallest stock unit); ck_puc_factor_min_one skipped, Owner reconcile',
            dirty;
    END IF;

    ALTER TABLE product_schema.product_unit_conversions
        ADD CONSTRAINT ck_puc_base_factor_one
        CHECK (NOT is_base OR conversion_factor = 1);
END $$;

CREATE INDEX IF NOT EXISTS idx_products_initial_status
    ON product_schema.products (initial_product, status);
CREATE INDEX IF NOT EXISTS idx_mpa_merchant_source
    ON product_schema.merchant_product_assignment (merchant_id, source_product_id);
CREATE INDEX IF NOT EXISTS idx_puc_merchant_barcode
    ON product_schema.product_unit_conversions (merchant_id, lower(barcode))
    WHERE status = 'ACTIVE' AND barcode IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_puc_product_status
    ON product_schema.product_unit_conversions (product_id, status);

-- 8. STORE_PRODUCT_OVERRIDE: da seed V5_13, phan loai STORE/
-- REDELEGABLE V5_83, da co trong snapshot BE/FE + ViewActionCatalogue.
-- Chuan hoa mo ta tieng Viet, grant Owner templates, assert ACTIVE.
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description,
     status, permission_scope, delegable, grant_classification,
     created_at, updated_at)
VALUES
 ('v5-143-store-product-override', 'STORE_PRODUCT_OVERRIDE', 'STORE',
  'PRODUCT_OVERRIDE', 'POSADVANCE',
  'Điều chỉnh cài đặt bán sản phẩm tại điểm kinh doanh',
  'ACTIVE', 'STORE', true, 'REDELEGABLE', now(), now())
ON CONFLICT (code) DO UPDATE
SET description = EXCLUDED.description,
    status = 'ACTIVE',
    permission_scope = 'STORE',
    delegable = true,
    grant_classification = 'REDELEGABLE',
    updated_at = now();

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(),
       'V5_143_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code = 'STORE_PRODUCT_OVERRIDE'
 AND p.permission_scope = 'STORE' AND p.status = 'ACTIVE'
WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
  AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
  AND r.initial_role = true AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

DO $$
BEGIN
    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code = 'STORE_PRODUCT_OVERRIDE'
         AND p.permission_scope = 'STORE'
         AND p.grant_classification = 'REDELEGABLE'
         AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id
         AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER')
          AND r.merchant_id IS NULL AND r.owner_scope = 'SYSTEM'
          AND r.owner_id IS NULL AND r.initial_role = true
          AND r.status = 'ACTIVE') <> 2
    THEN
        RAISE EXCEPTION 'V5_143 Owner roles missing active STORE_PRODUCT_OVERRIDE grants';
    END IF;
END $$;
