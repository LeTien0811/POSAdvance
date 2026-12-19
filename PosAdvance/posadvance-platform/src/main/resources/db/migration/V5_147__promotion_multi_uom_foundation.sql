-- V5_147: Dot 5 Promotion Commit 1 — nen khuyen mai da don vi (Multi-UOM).
--
-- Nen da re-verify: nhanh muse/promotion-dot5-multi-uom @ 3c04e7f
-- (nen Dot 4 Pricing, migration max V5_146) nen so trong ke tiep la
-- V5_147. Owner phat GO Dot 5 ngay 2026-12-19 (ke hoach ghi QUEUED
-- cho UAT Dot 4; Dot 4 chua ghi UAT sach). Commit nay
-- IMPLEMENTED_UNVERIFIED, tests NOT_RUN phia Muse.
--
-- Pre-flight read-only @ 3c04e7f (ke hoach Dot 5 muc 3):
--   * promotion_items.merchant_product_id varchar(255) chua
--     products.product_id (caller PromotionService goi
--     ProductApi.existsProduct(merchantId, merchantProductId) voi
--     tham so productId; PriceCalculationService tra cuu
--     getProductSummaryById(merchantProductId)). Van anh xa an toan
--     du phong qua merchant_product_assignment dung Chuoi Kinh
--     Doanh, khong khop ca hai thi unit_code NULL + NOTICE.
--   * promotions.version bigint NOT NULL + @Version da co (khong tao
--     lai; ADD COLUMN IF NOT EXISTS chi de phong fresh DB lech).
--   * Han muc hien huu la ngan sach budget_amount/
--     budget_claimed_amount, khong co max_claims/claimed_count.
--   * promotion_claims unique (promotion_id, source_type, source_id);
--     release ledger promotion_claim_releases unique
--     (promotion_claim_id, return_id) la khoa idempotent hien huu
--     (return_id dong vai releaseRef) — khong tao cot/bang song song.
--     Luu y Commit 2a: co che hien huu hoan ngan sach khi tra hang
--     (DEC-08), can doi chieu quyet dinh Dot 5 "tra hang sau hoan
--     tat khong hoan suat" truoc khi doi hanh vi claim/release.
--   * Snapshot OrderItem V5_89 chi co base_unit_price,
--     line_discount_total, promotion_snapshot TEXT (+ selling_unit);
--     thieu unitCode/nominalDiscount/appliedDiscount/
--     cappedByLegalLimit/concentratedProgram -> bo sung additive.
--   * Quyen PROMOTION_READ/CREATE/UPDATE/DELETE scope MERCHANT da
--     seed V5_112 (DELETE PROTECTED, con lai REDELEGABLE); chua co
--     PROMOTION_MANAGE. Legacy PROMOTION_CATALOG/MANAGEMENT song song.
--   * starts_at/ends_at timestamp khong mui gio, du lieu cu la gio
--     tuong Asia/Ho_Chi_Minh nhu Dot 4.
--
-- Quyet dinh Owner khoa (ke hoach Dot 5 muc 2 + muc 10, binding):
--   * unit_code NOT NULL moi item, cam wildcard NULL; backfill don
--     vi co so; unique (promotion_id, merchant_product_id, unit_code).
--   * TIMESTAMPTZ song song starts_at_tz/ends_at_tz backfill
--     AT TIME ZONE 'Asia/Ho_Chi_Minh', CHECK starts<ends; entity
--     Instant chi ghi cot tz (khong dual-write cot cu, cot cu go
--     NOT NULL o day va DROP o commit don sau UAT sach).
--   * concentrated_program + legal_reference, DB CHECK muc 10.4.
--   * promotion_change_audit append-only (khuon pricing V5_145).
--   * Seed PROMOTION_MANAGE (MERCHANT/REDELEGABLE) grant
--     GROUP_OWNER + V2_MERCHANT_OWNER, legacy song song.
--   * Du lieu ban (item khong anh xa, ends<=starts): NOTICE so luong
--     va DUNG rang buoc lien quan, khong auto-repair du lieu that,
--     khong lam Flyway vo tren DB ban.
-- Khong JOIN SQL Pricing<->Promotion, khong FK xuyen module moi,
-- BigDecimal numeric(19,4).

SET LOCAL lock_timeout = '5s';

LOCK TABLE catalog_schema.promotions,
           catalog_schema.promotion_items,
           catalog_schema.promotion_stores,
           catalog_schema.promotion_claims,
           catalog_schema.promotion_claim_releases,
           authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- =====================================================================
-- 1. Cot moi (additive)
-- =====================================================================
ALTER TABLE catalog_schema.promotion_items
    ADD COLUMN IF NOT EXISTS unit_code varchar(32);
ALTER TABLE catalog_schema.promotions
    ADD COLUMN IF NOT EXISTS starts_at_tz timestamptz,
    ADD COLUMN IF NOT EXISTS ends_at_tz timestamptz,
    ADD COLUMN IF NOT EXISTS concentrated_program boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS legal_reference varchar(500),
    ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

-- =====================================================================
-- 2. UNIQUE item: go khoa cu (promotion_id, merchant_product_id),
--    tao khoa moi co unit_code TRUOC backfill (mot san pham nhieu
--    don vi khong va khoa cu; dong unit_code NULL khong chan nhau).
-- =====================================================================
ALTER TABLE catalog_schema.promotion_items
    DROP CONSTRAINT IF EXISTS ukjoc4rt7ca2ar6xdjty4oph5n1;

DO $$
DECLARE
    uq record;
BEGIN
    FOR uq IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE c.contype = 'u' AND n.nspname = 'catalog_schema'
          AND t.relname = 'promotion_items'
          AND (SELECT array_agg(a.attname::text ORDER BY a.attname::text)
               FROM unnest(c.conkey) AS k
               JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = k)
              = ARRAY['merchant_product_id', 'promotion_id']
    LOOP
        EXECUTE format('ALTER TABLE catalog_schema.promotion_items DROP CONSTRAINT %I',
                       uq.conname);
        RAISE NOTICE 'V5_147 dropped legacy promotion_items unique %', uq.conname;
    END LOOP;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'uk_promotion_item_product_unit'
                     AND conrelid = 'catalog_schema.promotion_items'::regclass) THEN
        ALTER TABLE catalog_schema.promotion_items
            ADD CONSTRAINT uk_promotion_item_product_unit
            UNIQUE (promotion_id, merchant_product_id, unit_code);
    END IF;
END $$;

-- =====================================================================
-- 3. Backfill unit_code = don vi co so cho item cu
--    Nguon nhu V5_145: products.base_uom_code, roi dong quy doi
--    is_base dung Chuoi, roi cot legacy products.unit_code.
--    Duong 1: merchant_product_id la product_id (bang chung caller).
--    Duong 2: merchant_product_id la assignment_id dung Chuoi thi
--    anh xa sang product cua assignment. Khong khop: giu NULL.
-- =====================================================================
UPDATE catalog_schema.promotion_items i
SET unit_code = upper(btrim(src.base_unit))
FROM (
    SELECT item.promotion_item_id AS row_id,
           COALESCE(NULLIF(btrim(pr.base_uom_code), ''),
                    conv.selling_unit_code,
                    NULLIF(btrim(pr.unit_code), '')) AS base_unit
    FROM catalog_schema.promotion_items item
    JOIN catalog_schema.promotions p
      ON p.promotion_id = item.promotion_id
    JOIN product_schema.products pr
      ON pr.product_id = item.merchant_product_id
    LEFT JOIN product_schema.product_unit_conversions conv
      ON conv.merchant_id = p.merchant_id
     AND conv.product_id = pr.product_id AND conv.is_base
    WHERE item.unit_code IS NULL
) src
WHERE i.promotion_item_id = src.row_id
  AND i.unit_code IS NULL
  AND src.base_unit IS NOT NULL;

UPDATE catalog_schema.promotion_items i
SET unit_code = upper(btrim(src.base_unit))
FROM (
    SELECT item.promotion_item_id AS row_id,
           COALESCE(NULLIF(btrim(pr.base_uom_code), ''),
                    conv.selling_unit_code,
                    NULLIF(btrim(pr.unit_code), '')) AS base_unit
    FROM catalog_schema.promotion_items item
    JOIN catalog_schema.promotions p
      ON p.promotion_id = item.promotion_id
    JOIN product_schema.merchant_product_assignment mpa
      ON mpa.merchant_product_assignment_id = item.merchant_product_id
     AND mpa.merchant_id = p.merchant_id
    JOIN product_schema.products pr ON pr.product_id = mpa.product_id
    LEFT JOIN product_schema.product_unit_conversions conv
      ON conv.merchant_id = p.merchant_id
     AND conv.product_id = pr.product_id AND conv.is_base
    WHERE item.unit_code IS NULL
) src
WHERE i.promotion_item_id = src.row_id
  AND i.unit_code IS NULL
  AND src.base_unit IS NOT NULL;

-- Bao cao du lieu ban cho Owner (chi NOTICE, khong sua/xoa).
DO $$
DECLARE
    n_unmapped bigint;
    n_bad_range bigint;
    n_stacking bigint;
    n_buy_x_get_y bigint;
BEGIN
    SELECT count(*) INTO n_unmapped
    FROM catalog_schema.promotion_items WHERE unit_code IS NULL;
    SELECT count(*) INTO n_bad_range
    FROM catalog_schema.promotions WHERE ends_at <= starts_at;
    SELECT count(*) INTO n_stacking
    FROM catalog_schema.promotions
    WHERE status = 'PUBLISHED' AND conflict_policy = 'STACKING';
    SELECT count(*) INTO n_buy_x_get_y
    FROM catalog_schema.promotion_items i
    JOIN catalog_schema.promotions p ON p.promotion_id = i.promotion_id
    WHERE p.status = 'PUBLISHED' AND i.pricing_method = 'BUY_X_GET_Y';
    RAISE NOTICE 'V5_147 pre-flight dirty data: items_unit_code_unmapped=%, promotions_ends<=starts=%, published_STACKING=%, published_BUY_X_GET_Y_items=% (Owner doi soat neu > 0, khong auto-repair)',
        n_unmapped, n_bad_range, n_stacking, n_buy_x_get_y;
END $$;

-- NOT NULL unit_code chi khi sach; ban thi SKIPPED + NOTICE.
DO $$
DECLARE
    n_null bigint;
BEGIN
    SELECT count(*) INTO n_null
    FROM catalog_schema.promotion_items WHERE unit_code IS NULL;
    IF n_null = 0 THEN
        ALTER TABLE catalog_schema.promotion_items
            ALTER COLUMN unit_code SET NOT NULL;
        RAISE NOTICE 'V5_147 NOT NULL promotion_items.unit_code applied';
    ELSE
        RAISE NOTICE 'V5_147 NOT NULL promotion_items.unit_code SKIPPED: % unmapped row(s) (Owner xu ly, khong ep)',
            n_null;
    END IF;
END $$;

-- =====================================================================
-- 4. TIMESTAMPTZ canonical: backfill gio tuong Asia/Ho_Chi_Minh,
--    doi soat lech, go NOT NULL cot cu (entity khong dual-write),
--    NOT NULL + CHECK khoang gate du lieu ban.
-- =====================================================================
UPDATE catalog_schema.promotions
SET starts_at_tz = starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh',
    ends_at_tz = ends_at AT TIME ZONE 'Asia/Ho_Chi_Minh'
WHERE (starts_at_tz IS NULL OR ends_at_tz IS NULL)
  AND starts_at IS NOT NULL AND ends_at IS NOT NULL;

DO $$
DECLARE
    n_mismatch bigint;
    n_missing bigint;
    n_bad_range bigint;
BEGIN
    SELECT count(*) INTO n_mismatch
    FROM catalog_schema.promotions
    WHERE starts_at IS NOT NULL AND ends_at IS NOT NULL
      AND (starts_at_tz <> starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh'
           OR ends_at_tz <> ends_at AT TIME ZONE 'Asia/Ho_Chi_Minh');
    SELECT count(*) INTO n_missing
    FROM catalog_schema.promotions
    WHERE starts_at_tz IS NULL OR ends_at_tz IS NULL;
    SELECT count(*) INTO n_bad_range
    FROM catalog_schema.promotions
    WHERE ends_at_tz <= starts_at_tz;
    RAISE NOTICE 'V5_147 promotions tz reconcile: mismatch_vs_legacy=%, missing_tz=%, ends_at_tz<=starts_at_tz=% (khong ghi de, Owner doi soat neu > 0)',
        n_mismatch, n_missing, n_bad_range;

    -- Entity Dot 5 chi ghi cot tz: cot cu phai bo NOT NULL de duong
    -- ghi moi khong vo; cot cu giu doi soat toi commit don sau UAT.
    ALTER TABLE catalog_schema.promotions
        ALTER COLUMN starts_at DROP NOT NULL;
    ALTER TABLE catalog_schema.promotions
        ALTER COLUMN ends_at DROP NOT NULL;

    IF n_missing = 0 AND n_bad_range = 0 THEN
        ALTER TABLE catalog_schema.promotions
            ALTER COLUMN starts_at_tz SET NOT NULL;
        ALTER TABLE catalog_schema.promotions
            ALTER COLUMN ends_at_tz SET NOT NULL;
        RAISE NOTICE 'V5_147 NOT NULL starts_at_tz/ends_at_tz applied';
    ELSE
        RAISE NOTICE 'V5_147 NOT NULL starts_at_tz/ends_at_tz SKIPPED: missing_tz=%, bad_range=% (Owner xu ly, khong ep)',
            n_missing, n_bad_range;
    END IF;

    IF n_bad_range = 0 AND NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'ck_promotions_range_tz'
          AND conrelid = 'catalog_schema.promotions'::regclass
    ) THEN
        ALTER TABLE catalog_schema.promotions
            ADD CONSTRAINT ck_promotions_range_tz
            CHECK (ends_at_tz IS NULL OR starts_at_tz < ends_at_tz);
        RAISE NOTICE 'V5_147 promotions tz range CHECK applied';
    ELSE
        RAISE NOTICE 'V5_147 promotions tz range CHECK SKIPPED (da co hoac bad_range=%)',
            n_bad_range;
    END IF;
END $$;

-- =====================================================================
-- 5. CHECK chuong trinh tap trung (muc 10.4): cot moi mac dinh
--    false nen du lieu cu luon sach, dat thang.
-- =====================================================================
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_promotions_concentrated_legal'
                     AND conrelid = 'catalog_schema.promotions'::regclass) THEN
        ALTER TABLE catalog_schema.promotions
            ADD CONSTRAINT ck_promotions_concentrated_legal
            CHECK (NOT concentrated_program
                   OR (legal_reference IS NOT NULL
                       AND length(btrim(legal_reference)) > 0));
        RAISE NOTICE 'V5_147 concentrated_program legal_reference CHECK applied';
    END IF;
END $$;

-- =====================================================================
-- 6. promotion_change_audit append-only (khuon V5_145 muc 12)
-- =====================================================================
CREATE TABLE IF NOT EXISTS catalog_schema.promotion_change_audit (
    audit_id varchar(255) PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    promotion_id varchar(255) NOT NULL,
    action varchar(32) NOT NULL
        CHECK (action IN ('CREATE', 'UPDATE', 'PUBLISH', 'CANCEL',
                          'CLONE', 'DELETE_DRAFT')),
    actor_membership_id varchar(255),
    context_type varchar(16),
    context_id varchar(255),
    before_snapshot text,
    after_snapshot text,
    reason varchar(500),
    correlation_id varchar(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_promotion_audit_promotion_time
    ON catalog_schema.promotion_change_audit (promotion_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_promotion_audit_merchant_time
    ON catalog_schema.promotion_change_audit (merchant_id, created_at DESC);

CREATE OR REPLACE FUNCTION catalog_schema.reject_promotion_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Promotion audit is append-only'; END; $$;
DROP TRIGGER IF EXISTS promotion_audit_immutable ON catalog_schema.promotion_change_audit;
CREATE TRIGGER promotion_audit_immutable
    BEFORE UPDATE OR DELETE ON catalog_schema.promotion_change_audit
    FOR EACH ROW EXECUTE FUNCTION catalog_schema.reject_promotion_audit_mutation();

-- =====================================================================
-- 7. Index doc theo ke hoach muc 4
-- =====================================================================
CREATE INDEX IF NOT EXISTS idx_promotions_merchant_status_time
    ON catalog_schema.promotions (merchant_id, status, starts_at_tz, ends_at_tz);
CREATE INDEX IF NOT EXISTS idx_promotion_items_product_unit
    ON catalog_schema.promotion_items (merchant_product_id, unit_code);
CREATE INDEX IF NOT EXISTS idx_promotion_stores_store_promotion
    ON catalog_schema.promotion_stores (store_id, promotion_id);

-- =====================================================================
-- 8. Claim/release: giu co che hien huu, chi dam bao unique
--    idempotent ton tai (gate trung khoa, khong tao song song).
--    return_id la releaseRef cua ledger hien huu.
-- =====================================================================
DO $$
DECLARE
    n_dup_claim bigint;
    n_dup_release bigint;
BEGIN
    SELECT count(*) INTO n_dup_claim FROM (
        SELECT 1 FROM catalog_schema.promotion_claims
        GROUP BY promotion_id, source_type, source_id
        HAVING count(*) > 1) d;
    SELECT count(*) INTO n_dup_release FROM (
        SELECT 1 FROM catalog_schema.promotion_claim_releases
        GROUP BY promotion_claim_id, return_id
        HAVING count(*) > 1) d;

    IF n_dup_claim = 0 AND NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'uk_promotion_claim_source'
          AND conrelid = 'catalog_schema.promotion_claims'::regclass) THEN
        ALTER TABLE catalog_schema.promotion_claims
            ADD CONSTRAINT uk_promotion_claim_source
            UNIQUE (promotion_id, source_type, source_id);
        RAISE NOTICE 'V5_147 uk_promotion_claim_source applied';
    ELSE
        RAISE NOTICE 'V5_147 uk_promotion_claim_source kept/skipped (dup_groups=%)',
            n_dup_claim;
    END IF;

    IF n_dup_release = 0 AND NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'uk_promotion_claim_release_return'
          AND conrelid = 'catalog_schema.promotion_claim_releases'::regclass) THEN
        ALTER TABLE catalog_schema.promotion_claim_releases
            ADD CONSTRAINT uk_promotion_claim_release_return
            UNIQUE (promotion_claim_id, return_id);
        RAISE NOTICE 'V5_147 uk_promotion_claim_release_return applied';
    ELSE
        RAISE NOTICE 'V5_147 uk_promotion_claim_release_return kept/skipped (dup_groups=%)',
            n_dup_release;
    END IF;
END $$;

-- =====================================================================
-- 9. Snapshot OrderItem additive (muc 10.4): don cu giu NULL,
--    khong suy dien giam gia lich su.
-- =====================================================================
ALTER TABLE order_schema.order_items
    ADD COLUMN IF NOT EXISTS promotion_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS promotion_nominal_discount numeric(19, 4),
    ADD COLUMN IF NOT EXISTS promotion_applied_discount numeric(19, 4),
    ADD COLUMN IF NOT EXISTS promotion_capped_by_legal_limit boolean,
    ADD COLUMN IF NOT EXISTS promotion_concentrated_program boolean;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'ck_order_item_promotion_discount_nonneg'
                     AND conrelid = 'order_schema.order_items'::regclass) THEN
        ALTER TABLE order_schema.order_items
            ADD CONSTRAINT ck_order_item_promotion_discount_nonneg
            CHECK ((promotion_nominal_discount IS NULL
                    OR promotion_nominal_discount >= 0)
               AND (promotion_applied_discount IS NULL
                    OR promotion_applied_discount >= 0));
        RAISE NOTICE 'V5_147 order item promotion discount CHECK applied';
    END IF;
END $$;

-- =====================================================================
-- 10. Seed PROMOTION_MANAGE + grant Owner (khuon V5_145 muc 13)
-- =====================================================================
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-147-promotion-manage','PROMOTION_MANAGE','PROMOTION','MANAGE','POSADVANCE',
  'Quản lý chương trình khuyến mãi của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now())
ON CONFLICT (code) DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('PROMOTION_MANAGE','MERCHANT','REDELEGABLE'),
                     ('PROMOTION_READ','MERCHANT','REDELEGABLE'))
             AS expected(code, permission_scope, grant_classification)
        LEFT JOIN authorization_schema.permissions p ON p.code = expected.code
        WHERE p.permission_id IS NULL
           OR p.status IS DISTINCT FROM 'ACTIVE'
           OR p.permission_scope IS DISTINCT FROM expected.permission_scope
           OR p.grant_classification IS DISTINCT FROM expected.grant_classification
    ) THEN
        RAISE EXCEPTION 'V5_147 promotion permission metadata conflict';
    END IF;
END $$;

-- GROUP_OWNER + V2_MERCHANT_OWNER (template onboarding Merchant doc
-- lap) nhan PROMOTION_MANAGE: backfill role hien huu + Merchant moi
-- co quyen ngay tu onboarding. Kich hoat lai link da co (V5_125).
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_147_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code = 'PROMOTION_MANAGE'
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
          ON p.code = 'PROMOTION_MANAGE'
         AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
          AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
          AND r.initial_role = true AND r.status = 'ACTIVE') <> 2
    THEN
        RAISE EXCEPTION 'V5_147 Owner roles missing active PROMOTION_MANAGE grants';
    END IF;
    RAISE NOTICE 'V5_147 PROMOTION_MANAGE seeded + GROUP_OWNER/V2_MERCHANT_OWNER active grants asserted';
END $$;
