-- V5_145: Dot 4 Pricing Commit 1 — nen gia da don vi (Multi-UOM).
--
-- Nen da re-verify: nhanh muse/pricing-dot4-multi-uom @ 5252c15
-- (nen Dot 3B, migration max V5_144) nen so trong ke tiep la V5_145.
-- Owner phat GO Dot 4 ngay 2026-12-19 (ke hoach ghi QUEUED cho UAT 3B);
-- commit nay IMPLEMENTED_UNVERIFIED, tests NOT_RUN phia Muse.
--
-- Quyet dinh Owner khoa (ke hoach Dot 4 muc 2 + muc 12, binding):
--   * Giu ADR-PRICING-004: 4 tang tenant STORE_SCHEDULED > STORE_BASE
--     > MERCHANT_SCHEDULED > MERCHANT_BASE > PRICE_NOT_CONFIGURED,
--     khong fallback SYSTEM_BASE. system_product_base_prices khong
--     dung o day, chi DROP o commit don cuoi sau UAT sach.
--   * Mo rong 3 bang tenant hien huu, khong hop nhat price_rules.
--     Khoa nghiep vu dich: (merchant_id, product_id, unit_code),
--     store base them store_id. product_id la khoa canonical moi;
--     merchant_product_id giu lai trong giai doan chuyen doi (caller
--     cu doc/ghi song song, Commit 2a chuyen caller, commit don go).
--     Audit caller @ 5252c15: merchant_product_id dang chua
--     products.product_id (PricingManagementService map theo
--     productId, PriceCalculationService nhan merchantProductId =
--     productId). Migration van anh xa an toan: khop product_id thi
--     giu nguyen, khop merchant_product_assignment_id (dung merchant)
--     thi map sang product_id, khong khop ca hai thi product_id NULL
--     + NOTICE, khong cast mu.
--   * Hap thu product_selling_unit_prices ACTIVE: store_id NULL ->
--     merchant_product_base_prices, store_id NOT NULL ->
--     store_product_base_prices (khong lam mat gia cap Diem). Trung
--     khoa cung so tien thi hop nhat; trung khoa khac so tien thi
--     DUNG hap thu dong do + NOTICE so luong, khong ghi de im lang.
--     Bang cu chua DROP (expand-contract, don sau UAT).
--   * Lich gia: status PUBLISHED chuan hoa thanh ACTIVE (enum
--     PricingStatus DRAFT/ACTIVE/CANCELLED/SUPERSEDED); cot
--     TIMESTAMPTZ song song starts_at_tz/ends_at_tz backfill
--     AT TIME ZONE 'Asia/Ho_Chi_Minh', cot cu go o commit don.
--   * Gia 0 hop le: CHECK base_sale_price >= 0 chi dat khi khong co
--     gia am (dirty-data gate + NOTICE, khong auto-repair).
--   * NOT NULL unit_code/product_id, CHECK ends>starts va exclusion
--     chong lich ACTIVE chi dat khi du lieu sach; ban thi NOTICE +
--     bo qua rang buoc lien quan, khong lam Flyway vo tren DB ban.
--   * Seed PRICING_MANAGE (MERCHANT/REDELEGABLE, mo rong
--     PRICING_READ) grant GROUP_OWNER + V2_MERCHANT_OWNER
--     (backfill + onboarding template), legacy PRICE_* song song.
--   * pricing_change_audit append-only (khuon Category V5_137).
-- Khong FK xuyen module, khong JOIN Promotion, BigDecimal numeric(19,4).

SET LOCAL lock_timeout = '5s';

LOCK TABLE catalog_schema.merchant_product_base_prices,
           catalog_schema.store_product_base_prices,
           catalog_schema.scheduled_product_pricings,
           catalog_schema.product_selling_unit_prices,
           authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- =====================================================================
-- 1. Cot moi (additive): product_id canonical + unit_code + TIMESTAMPTZ
-- =====================================================================
ALTER TABLE catalog_schema.merchant_product_base_prices
    ADD COLUMN IF NOT EXISTS product_id varchar(255),
    ADD COLUMN IF NOT EXISTS unit_code varchar(32);
ALTER TABLE catalog_schema.store_product_base_prices
    ADD COLUMN IF NOT EXISTS product_id varchar(255),
    ADD COLUMN IF NOT EXISTS unit_code varchar(32);
ALTER TABLE catalog_schema.scheduled_product_pricings
    ADD COLUMN IF NOT EXISTS product_id varchar(255),
    ADD COLUMN IF NOT EXISTS unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS starts_at_tz timestamptz,
    ADD COLUMN IF NOT EXISTS ends_at_tz timestamptz;

-- =====================================================================
-- 2. Go UNIQUE cu (khong unit_code), tao UNIQUE moi co unit_code
--    TRUOC backfill/hap thu (ke hoach muc 12.2: mot san pham nhieu
--    don vi ban khong va UNIQUE cu).
-- =====================================================================
ALTER TABLE catalog_schema.merchant_product_base_prices
    DROP CONSTRAINT IF EXISTS uk1jjj67gfwebc1ydbjucmc9wxm;
ALTER TABLE catalog_schema.store_product_base_prices
    DROP CONSTRAINT IF EXISTS uks9yh54jc4r8vrjw6c7i5n50vt;

-- Ra them UNIQUE cu cung tap cot duoi ten khac (fresh DB/Hibernate sinh
-- ten khac baseline) de khong sot rang buoc chan da don vi.
DO $$
DECLARE
    uq record;
BEGIN
    FOR uq IN
        SELECT c.conname, t.relname AS table_name
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE c.contype = 'u' AND n.nspname = 'catalog_schema'
          AND ((t.relname = 'merchant_product_base_prices' AND (
                    SELECT array_agg(a.attname::text ORDER BY a.attname::text)
                    FROM unnest(c.conkey) AS k
                    JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = k)
                = ARRAY['merchant_id', 'merchant_product_id'])
            OR (t.relname = 'store_product_base_prices' AND (
                    SELECT array_agg(a.attname::text ORDER BY a.attname::text)
                    FROM unnest(c.conkey) AS k
                    JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = k)
                = ARRAY['merchant_id', 'merchant_product_id', 'store_id']))
    LOOP
        EXECUTE format('ALTER TABLE catalog_schema.%I DROP CONSTRAINT %I',
                       uq.table_name, uq.conname);
        RAISE NOTICE 'V5_145 dropped legacy unique % on %', uq.conname, uq.table_name;
    END LOOP;
END $$;

-- UNIQUE dich tren khoa canonical. Dong chua anh xa duoc co
-- product_id/unit_code NULL nen khong chan nhau (NULL khong bang NULL);
-- NOT NULL chi dat o muc 9 khi du lieu sach.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'uq_merchant_base_price_unit'
                     AND conrelid = 'catalog_schema.merchant_product_base_prices'::regclass) THEN
        ALTER TABLE catalog_schema.merchant_product_base_prices
            ADD CONSTRAINT uq_merchant_base_price_unit
            UNIQUE (merchant_id, product_id, unit_code);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conname = 'uq_store_base_price_unit'
                     AND conrelid = 'catalog_schema.store_product_base_prices'::regclass) THEN
        ALTER TABLE catalog_schema.store_product_base_prices
            ADD CONSTRAINT uq_store_base_price_unit
            UNIQUE (merchant_id, store_id, product_id, unit_code);
    END IF;
END $$;

-- =====================================================================
-- 3. Anh xa merchant_product_id -> product_id (khong cast mu)
--    Uu tien khop products.product_id (bang chung caller), sau do
--    khop merchant_product_assignment_id dung merchant. Khong khop
--    ca hai: product_id NULL + NOTICE (dirty-data gate muc 9).
-- =====================================================================
UPDATE catalog_schema.merchant_product_base_prices p
SET product_id = p.merchant_product_id
WHERE p.product_id IS NULL
  AND EXISTS (SELECT 1 FROM product_schema.products pr
              WHERE pr.product_id = p.merchant_product_id);
UPDATE catalog_schema.merchant_product_base_prices p
SET product_id = mpa.product_id
FROM product_schema.merchant_product_assignment mpa
WHERE p.product_id IS NULL
  AND mpa.merchant_product_assignment_id = p.merchant_product_id
  AND mpa.merchant_id = p.merchant_id;

UPDATE catalog_schema.store_product_base_prices p
SET product_id = p.merchant_product_id
WHERE p.product_id IS NULL
  AND EXISTS (SELECT 1 FROM product_schema.products pr
              WHERE pr.product_id = p.merchant_product_id);
UPDATE catalog_schema.store_product_base_prices p
SET product_id = mpa.product_id
FROM product_schema.merchant_product_assignment mpa
WHERE p.product_id IS NULL
  AND mpa.merchant_product_assignment_id = p.merchant_product_id
  AND mpa.merchant_id = p.merchant_id;

UPDATE catalog_schema.scheduled_product_pricings p
SET product_id = p.merchant_product_id
WHERE p.product_id IS NULL
  AND EXISTS (SELECT 1 FROM product_schema.products pr
              WHERE pr.product_id = p.merchant_product_id);
UPDATE catalog_schema.scheduled_product_pricings p
SET product_id = mpa.product_id
FROM product_schema.merchant_product_assignment mpa
WHERE p.product_id IS NULL
  AND mpa.merchant_product_assignment_id = p.merchant_product_id
  AND mpa.merchant_id = p.merchant_id;

DO $$
DECLARE
    n_merchant bigint;
    n_store bigint;
    n_sched bigint;
BEGIN
    SELECT count(*) INTO n_merchant FROM catalog_schema.merchant_product_base_prices WHERE product_id IS NULL;
    SELECT count(*) INTO n_store FROM catalog_schema.store_product_base_prices WHERE product_id IS NULL;
    SELECT count(*) INTO n_sched FROM catalog_schema.scheduled_product_pricings WHERE product_id IS NULL;
    RAISE NOTICE 'V5_145 product_id unmapped rows: merchant_base=%, store_base=%, scheduled=% (giu NULL, Owner xu ly, khong tu bia)',
        n_merchant, n_store, n_sched;
END $$;

-- =====================================================================
-- 4. Backfill unit_code = don vi co so cho gia cu
--    Nguon: products.base_uom_code, roi dong quy doi is_base, roi cot
--    legacy products.unit_code. Gia cu la gia don vi co so theo
--    contract hien huu; dong khong anh xa duoc giu NULL + NOTICE.
--    Base price: chi backfill dong thang dau tien moi khoa dich
--    (row_number) de hai dong legacy cung map mot khoa khong va
--    UNIQUE moi; dong thua giu NULL + NOTICE, khong xoa/ghi de.
-- =====================================================================
UPDATE catalog_schema.merchant_product_base_prices p
SET unit_code = ranked.base_unit
FROM (
    SELECT src.merchant_product_base_price_id AS row_id, src.base_unit,
           row_number() OVER (
               PARTITION BY src.merchant_id, src.product_id, src.base_unit
               ORDER BY src.merchant_product_base_price_id) AS rn
    FROM (
        SELECT b.merchant_product_base_price_id, b.merchant_id, b.product_id,
               COALESCE(NULLIF(btrim(pr.base_uom_code), ''),
                        conv.selling_unit_code,
                        NULLIF(btrim(pr.unit_code), '')) AS base_unit
        FROM catalog_schema.merchant_product_base_prices b
        JOIN product_schema.products pr ON pr.product_id = b.product_id
        LEFT JOIN product_schema.product_unit_conversions conv
          ON conv.merchant_id = b.merchant_id
         AND conv.product_id = b.product_id AND conv.is_base
        WHERE b.unit_code IS NULL AND b.product_id IS NOT NULL
    ) src
    WHERE src.base_unit IS NOT NULL
) ranked
WHERE p.merchant_product_base_price_id = ranked.row_id
  AND ranked.rn = 1 AND p.unit_code IS NULL;

UPDATE catalog_schema.store_product_base_prices p
SET unit_code = ranked.base_unit
FROM (
    SELECT src.store_product_base_price_id AS row_id, src.base_unit,
           row_number() OVER (
               PARTITION BY src.merchant_id, src.store_id, src.product_id, src.base_unit
               ORDER BY src.store_product_base_price_id) AS rn
    FROM (
        SELECT b.store_product_base_price_id, b.merchant_id, b.store_id, b.product_id,
               COALESCE(NULLIF(btrim(pr.base_uom_code), ''),
                        conv.selling_unit_code,
                        NULLIF(btrim(pr.unit_code), '')) AS base_unit
        FROM catalog_schema.store_product_base_prices b
        JOIN product_schema.products pr ON pr.product_id = b.product_id
        LEFT JOIN product_schema.product_unit_conversions conv
          ON conv.merchant_id = b.merchant_id
         AND conv.product_id = b.product_id AND conv.is_base
        WHERE b.unit_code IS NULL AND b.product_id IS NOT NULL
    ) src
    WHERE src.base_unit IS NOT NULL
) ranked
WHERE p.store_product_base_price_id = ranked.row_id
  AND ranked.rn = 1 AND p.unit_code IS NULL;

UPDATE catalog_schema.scheduled_product_pricings p
SET unit_code = src.base_unit
FROM (
    SELECT b.pricing_id AS row_id,
           COALESCE(NULLIF(btrim(pr.base_uom_code), ''),
                    conv.selling_unit_code,
                    NULLIF(btrim(pr.unit_code), '')) AS base_unit
    FROM catalog_schema.scheduled_product_pricings b
    JOIN product_schema.products pr ON pr.product_id = b.product_id
    LEFT JOIN product_schema.product_unit_conversions conv
      ON conv.merchant_id = b.merchant_id
     AND conv.product_id = b.product_id AND conv.is_base
    WHERE b.unit_code IS NULL AND b.product_id IS NOT NULL
) src
WHERE p.pricing_id = src.row_id
  AND src.base_unit IS NOT NULL
  AND p.unit_code IS NULL;

DO $$
DECLARE
    n_merchant bigint;
    n_store bigint;
    n_sched bigint;
BEGIN
    SELECT count(*) INTO n_merchant FROM catalog_schema.merchant_product_base_prices WHERE unit_code IS NULL;
    SELECT count(*) INTO n_store FROM catalog_schema.store_product_base_prices WHERE unit_code IS NULL;
    SELECT count(*) INTO n_sched FROM catalog_schema.scheduled_product_pricings WHERE unit_code IS NULL;
    RAISE NOTICE 'V5_145 unit_code still NULL after base backfill: merchant_base=%, store_base=%, scheduled=% (NOT NULL gate o muc 9)',
        n_merchant, n_store, n_sched;
END $$;

-- =====================================================================
-- 5. Hap thu product_selling_unit_prices ACTIVE vao bang base dich
--    store_id NULL -> merchant base; store_id NOT NULL -> store base.
--    Trung khoa cung tien: hop nhat (khong chen). Trung khoa khac
--    tien: dung hap thu dong do + NOTICE. INACTIVE: khong hap thu.
--    Dedupe trong bang nguon (C2 muc 1): nhieu dong ACTIVE cung khoa
--    dich + cung gia/tien te thi chi hap thu 1 dong; cung khoa nhung
--    khac gia hoac tien te thi DUNG hap thu ca nhom + NOTICE (khong
--    tu chon dong thang, khong va UNIQUE dich lam vo Flyway).
-- =====================================================================
DO $$
DECLARE
    n_conflict_merchant bigint;
    n_same_merchant bigint;
    n_conflict_store bigint;
    n_same_store bigint;
    n_inactive bigint;
    n_orphan bigint;
    n_dup_merchant_same bigint;
    n_dup_merchant_diff bigint;
    n_dup_store_same bigint;
    n_dup_store_diff bigint;
BEGIN
    SELECT count(*) INTO n_inactive
    FROM catalog_schema.product_selling_unit_prices WHERE status <> 'ACTIVE';
    SELECT count(*) INTO n_orphan
    FROM catalog_schema.product_selling_unit_prices s
    WHERE s.status = 'ACTIVE'
      AND NOT EXISTS (SELECT 1 FROM product_schema.products pr
                      WHERE pr.product_id = s.product_id);

    SELECT count(*) INTO n_conflict_merchant
    FROM catalog_schema.product_selling_unit_prices s
    JOIN catalog_schema.merchant_product_base_prices b
      ON b.merchant_id = s.merchant_id AND b.product_id = s.product_id
     AND b.unit_code = s.selling_unit_code
    WHERE s.status = 'ACTIVE' AND s.store_id IS NULL
      AND b.base_sale_price <> s.sale_price;
    SELECT count(*) INTO n_same_merchant
    FROM catalog_schema.product_selling_unit_prices s
    JOIN catalog_schema.merchant_product_base_prices b
      ON b.merchant_id = s.merchant_id AND b.product_id = s.product_id
     AND b.unit_code = s.selling_unit_code
    WHERE s.status = 'ACTIVE' AND s.store_id IS NULL
      AND b.base_sale_price = s.sale_price;

    SELECT count(*) INTO n_conflict_store
    FROM catalog_schema.product_selling_unit_prices s
    JOIN catalog_schema.store_product_base_prices b
      ON b.merchant_id = s.merchant_id AND b.store_id = s.store_id
     AND b.product_id = s.product_id AND b.unit_code = s.selling_unit_code
    WHERE s.status = 'ACTIVE' AND s.store_id IS NOT NULL
      AND b.base_sale_price <> s.sale_price;
    SELECT count(*) INTO n_same_store
    FROM catalog_schema.product_selling_unit_prices s
    JOIN catalog_schema.store_product_base_prices b
      ON b.merchant_id = s.merchant_id AND b.store_id = s.store_id
     AND b.product_id = s.product_id AND b.unit_code = s.selling_unit_code
    WHERE s.status = 'ACTIVE' AND s.store_id IS NOT NULL
      AND b.base_sale_price = s.sale_price;

    SELECT count(*) INTO n_dup_merchant_same
    FROM (SELECT 1 FROM catalog_schema.product_selling_unit_prices s
          WHERE s.status = 'ACTIVE' AND s.store_id IS NULL
          GROUP BY s.merchant_id, s.product_id, s.selling_unit_code
          HAVING count(*) > 1
             AND count(s.sale_price) = count(*)
             AND count(DISTINCT s.sale_price) = 1
             AND count(s.currency_code) = count(*)
             AND count(DISTINCT s.currency_code) = 1) dup;
    SELECT count(*) INTO n_dup_merchant_diff
    FROM (SELECT 1 FROM catalog_schema.product_selling_unit_prices s
          WHERE s.status = 'ACTIVE' AND s.store_id IS NULL
          GROUP BY s.merchant_id, s.product_id, s.selling_unit_code
          HAVING count(*) > 1
             AND (count(s.sale_price) < count(*)
                  OR count(DISTINCT s.sale_price) > 1
                  OR count(s.currency_code) < count(*)
                  OR count(DISTINCT s.currency_code) > 1)) dup;
    SELECT count(*) INTO n_dup_store_same
    FROM (SELECT 1 FROM catalog_schema.product_selling_unit_prices s
          WHERE s.status = 'ACTIVE' AND s.store_id IS NOT NULL
          GROUP BY s.merchant_id, s.store_id, s.product_id,
                   s.selling_unit_code
          HAVING count(*) > 1
             AND count(s.sale_price) = count(*)
             AND count(DISTINCT s.sale_price) = 1
             AND count(s.currency_code) = count(*)
             AND count(DISTINCT s.currency_code) = 1) dup;
    SELECT count(*) INTO n_dup_store_diff
    FROM (SELECT 1 FROM catalog_schema.product_selling_unit_prices s
          WHERE s.status = 'ACTIVE' AND s.store_id IS NOT NULL
          GROUP BY s.merchant_id, s.store_id, s.product_id,
                   s.selling_unit_code
          HAVING count(*) > 1
             AND (count(s.sale_price) < count(*)
                  OR count(DISTINCT s.sale_price) > 1
                  OR count(s.currency_code) < count(*)
                  OR count(DISTINCT s.currency_code) > 1)) dup;

    RAISE NOTICE 'V5_145 selling-unit absorption pre-check: inactive_skipped=%, orphan_product=%, merchant_conflict_diff_price=%, merchant_same_price_merged=%, store_conflict_diff_price=%, store_same_price_merged=%, merchant_dup_source_same_price_groups=%, merchant_dup_source_diff_price_groups_skipped=%, store_dup_source_same_price_groups=%, store_dup_source_diff_price_groups_skipped=%',
        n_inactive, n_orphan, n_conflict_merchant, n_same_merchant,
        n_conflict_store, n_same_store,
        n_dup_merchant_same, n_dup_merchant_diff,
        n_dup_store_same, n_dup_store_diff;
END $$;

INSERT INTO catalog_schema.merchant_product_base_prices
    (merchant_product_base_price_id, merchant_id, merchant_product_id,
     product_id, unit_code, base_sale_price, currency_code, pricing_mode,
     status, updated_by_membership_id, updated_at, version)
SELECT gen_random_uuid()::text, s.merchant_id, s.product_id,
       s.product_id, s.selling_unit_code, s.sale_price, s.currency_code,
       'MANUAL', 'ACTIVE', s.updated_by, LOCALTIMESTAMP, 0
FROM (
    SELECT src.*,
           row_number() OVER (
               PARTITION BY src.merchant_id, src.product_id,
                            src.selling_unit_code
               ORDER BY src.sale_price, src.currency_code,
                        src.updated_by NULLS LAST) AS rn,
           count(*) OVER w AS dup_count,
           count(src.sale_price) OVER w AS dup_price_count,
           min(src.sale_price) OVER w AS dup_min_price,
           max(src.sale_price) OVER w AS dup_max_price,
           count(src.currency_code) OVER w AS dup_currency_count,
           min(src.currency_code) OVER w AS dup_min_currency,
           max(src.currency_code) OVER w AS dup_max_currency
    FROM catalog_schema.product_selling_unit_prices src
    WHERE src.status = 'ACTIVE' AND src.store_id IS NULL
    WINDOW w AS (PARTITION BY src.merchant_id, src.product_id,
                              src.selling_unit_code)
) s
WHERE s.rn = 1
  AND s.dup_price_count = s.dup_count
  AND s.dup_min_price = s.dup_max_price
  AND s.dup_currency_count = s.dup_count
  AND s.dup_min_currency = s.dup_max_currency
  AND NOT EXISTS (
      SELECT 1 FROM catalog_schema.merchant_product_base_prices b
      WHERE b.merchant_id = s.merchant_id AND b.product_id = s.product_id
        AND b.unit_code = s.selling_unit_code);

INSERT INTO catalog_schema.store_product_base_prices
    (store_product_base_price_id, merchant_id, store_id,
     merchant_product_id, product_id, unit_code, base_sale_price,
     currency_code, status, updated_by_membership_id, updated_at, version)
SELECT gen_random_uuid()::text, s.merchant_id, s.store_id,
       s.product_id, s.product_id, s.selling_unit_code, s.sale_price,
       s.currency_code, 'ACTIVE', s.updated_by, LOCALTIMESTAMP, 0
FROM (
    SELECT src.*,
           row_number() OVER (
               PARTITION BY src.merchant_id, src.store_id,
                            src.product_id, src.selling_unit_code
               ORDER BY src.sale_price, src.currency_code,
                        src.updated_by NULLS LAST) AS rn,
           count(*) OVER w AS dup_count,
           count(src.sale_price) OVER w AS dup_price_count,
           min(src.sale_price) OVER w AS dup_min_price,
           max(src.sale_price) OVER w AS dup_max_price,
           count(src.currency_code) OVER w AS dup_currency_count,
           min(src.currency_code) OVER w AS dup_min_currency,
           max(src.currency_code) OVER w AS dup_max_currency
    FROM catalog_schema.product_selling_unit_prices src
    WHERE src.status = 'ACTIVE' AND src.store_id IS NOT NULL
    WINDOW w AS (PARTITION BY src.merchant_id, src.store_id,
                              src.product_id, src.selling_unit_code)
) s
WHERE s.rn = 1
  AND s.dup_price_count = s.dup_count
  AND s.dup_min_price = s.dup_max_price
  AND s.dup_currency_count = s.dup_count
  AND s.dup_min_currency = s.dup_max_currency
  AND NOT EXISTS (
      SELECT 1 FROM catalog_schema.store_product_base_prices b
      WHERE b.merchant_id = s.merchant_id AND b.store_id = s.store_id
        AND b.product_id = s.product_id AND b.unit_code = s.selling_unit_code);

-- =====================================================================
-- 6. Lich gia: PUBLISHED -> ACTIVE + CHECK vong doi moi (gate ban)
-- =====================================================================
DO $$
DECLARE
    chk record;
BEGIN
    FOR chk IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE c.contype = 'c' AND n.nspname = 'catalog_schema'
          AND t.relname = 'scheduled_product_pricings'
          AND pg_get_constraintdef(c.oid) LIKE '%status%'
          AND pg_get_constraintdef(c.oid) LIKE '%PUBLISHED%'
    LOOP
        EXECUTE format('ALTER TABLE catalog_schema.scheduled_product_pricings DROP CONSTRAINT %I',
                       chk.conname);
        RAISE NOTICE 'V5_145 dropped legacy scheduled status check %', chk.conname;
    END LOOP;
END $$;

UPDATE catalog_schema.scheduled_product_pricings
SET status = 'ACTIVE'
WHERE status = 'PUBLISHED';

DO $$
DECLARE
    n_unknown bigint;
BEGIN
    SELECT count(*) INTO n_unknown
    FROM catalog_schema.scheduled_product_pricings
    WHERE status NOT IN ('DRAFT', 'ACTIVE', 'CANCELLED', 'SUPERSEDED');
    IF n_unknown = 0 THEN
        IF NOT EXISTS (SELECT 1 FROM pg_constraint
                       WHERE conname = 'ck_scheduled_pricing_status'
                         AND conrelid = 'catalog_schema.scheduled_product_pricings'::regclass) THEN
            ALTER TABLE catalog_schema.scheduled_product_pricings
                ADD CONSTRAINT ck_scheduled_pricing_status
                CHECK (status IN ('DRAFT', 'ACTIVE', 'CANCELLED', 'SUPERSEDED'));
        END IF;
        RAISE NOTICE 'V5_145 scheduled status CHECK DRAFT/ACTIVE/CANCELLED/SUPERSEDED applied';
    ELSE
        RAISE NOTICE 'V5_145 scheduled status CHECK SKIPPED: % row(s) outside lifecycle, Owner xu ly', n_unknown;
    END IF;
END $$;

-- =====================================================================
-- 7. TIMESTAMPTZ song song: du lieu cu la gio Asia/Ho_Chi_Minh
-- =====================================================================
UPDATE catalog_schema.scheduled_product_pricings
SET starts_at_tz = starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh',
    ends_at_tz = ends_at AT TIME ZONE 'Asia/Ho_Chi_Minh'
WHERE starts_at_tz IS NULL OR ends_at_tz IS NULL;

DO $$
DECLARE
    n_total bigint;
    n_missing bigint;
    n_bad_range bigint;
BEGIN
    SELECT count(*) INTO n_total FROM catalog_schema.scheduled_product_pricings;
    SELECT count(*) INTO n_missing FROM catalog_schema.scheduled_product_pricings
    WHERE starts_at_tz IS NULL OR ends_at_tz IS NULL;
    SELECT count(*) INTO n_bad_range FROM catalog_schema.scheduled_product_pricings
    WHERE ends_at_tz <= starts_at_tz;
    RAISE NOTICE 'V5_145 scheduled TIMESTAMPTZ backfill (Asia/Ho_Chi_Minh): total=%, missing_tz=%, ends_at<=starts_at=%',
        n_total, n_missing, n_bad_range;
    IF n_missing = 0 AND n_bad_range = 0 THEN
        IF NOT EXISTS (SELECT 1 FROM pg_constraint
                       WHERE conname = 'ck_scheduled_pricing_range_tz'
                         AND conrelid = 'catalog_schema.scheduled_product_pricings'::regclass) THEN
            ALTER TABLE catalog_schema.scheduled_product_pricings
                ADD CONSTRAINT ck_scheduled_pricing_range_tz
                CHECK (ends_at_tz IS NULL OR starts_at_tz < ends_at_tz);
        END IF;
        RAISE NOTICE 'V5_145 scheduled range CHECK (starts_at_tz < ends_at_tz) applied';
    ELSE
        RAISE NOTICE 'V5_145 scheduled range CHECK SKIPPED due dirty range/missing tz';
    END IF;
END $$;

-- =====================================================================
-- 8. CHECK gia >= 0 (gia 0 hop le) — gate gia am
-- =====================================================================
DO $$
DECLARE
    n_neg bigint;
BEGIN
    SELECT (SELECT count(*) FROM catalog_schema.merchant_product_base_prices WHERE base_sale_price < 0)
         + (SELECT count(*) FROM catalog_schema.store_product_base_prices WHERE base_sale_price < 0)
         + (SELECT count(*) FROM catalog_schema.scheduled_product_pricings WHERE base_sale_price < 0)
    INTO n_neg;
    IF n_neg = 0 THEN
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_merchant_base_price_nonneg'
                       AND conrelid = 'catalog_schema.merchant_product_base_prices'::regclass) THEN
            ALTER TABLE catalog_schema.merchant_product_base_prices
                ADD CONSTRAINT ck_merchant_base_price_nonneg CHECK (base_sale_price >= 0);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_store_base_price_nonneg'
                       AND conrelid = 'catalog_schema.store_product_base_prices'::regclass) THEN
            ALTER TABLE catalog_schema.store_product_base_prices
                ADD CONSTRAINT ck_store_base_price_nonneg CHECK (base_sale_price >= 0);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_scheduled_price_nonneg'
                       AND conrelid = 'catalog_schema.scheduled_product_pricings'::regclass) THEN
            ALTER TABLE catalog_schema.scheduled_product_pricings
                ADD CONSTRAINT ck_scheduled_price_nonneg
                CHECK (base_sale_price IS NULL OR base_sale_price >= 0);
        END IF;
        RAISE NOTICE 'V5_145 price >= 0 CHECKs applied (gia 0 hop le)';
    ELSE
        RAISE NOTICE 'V5_145 price >= 0 CHECKs SKIPPED: % negative price row(s), Owner xu ly', n_neg;
    END IF;
END $$;

-- =====================================================================
-- 9. NOT NULL product_id/unit_code — gate du lieu ban tung bang
-- =====================================================================
DO $$
DECLARE
    tbl text;
    n_null bigint;
BEGIN
    FOREACH tbl IN ARRAY ARRAY['merchant_product_base_prices',
                               'store_product_base_prices',
                               'scheduled_product_pricings'] LOOP
        EXECUTE format('SELECT count(*) FROM catalog_schema.%I WHERE product_id IS NULL OR unit_code IS NULL', tbl)
            INTO n_null;
        IF n_null = 0 THEN
            EXECUTE format('ALTER TABLE catalog_schema.%I ALTER COLUMN product_id SET NOT NULL', tbl);
            EXECUTE format('ALTER TABLE catalog_schema.%I ALTER COLUMN unit_code SET NOT NULL', tbl);
            RAISE NOTICE 'V5_145 NOT NULL product_id/unit_code applied on %', tbl;
        ELSE
            RAISE NOTICE 'V5_145 NOT NULL product_id/unit_code SKIPPED on %: % unmapped row(s)', tbl, n_null;
        END IF;
    END LOOP;
END $$;

-- =====================================================================
-- 10. Index doc POS theo khoa (merchant, [store,] product, unit)
-- =====================================================================
CREATE INDEX IF NOT EXISTS idx_merchant_base_price_lookup
    ON catalog_schema.merchant_product_base_prices (merchant_id, product_id, unit_code, status);
CREATE INDEX IF NOT EXISTS idx_store_base_price_lookup
    ON catalog_schema.store_product_base_prices (merchant_id, store_id, product_id, unit_code, status);
CREATE INDEX IF NOT EXISTS idx_scheduled_price_lookup
    ON catalog_schema.scheduled_product_pricings (merchant_id, product_id, unit_code, status, starts_at_tz, ends_at_tz);
CREATE INDEX IF NOT EXISTS idx_scheduled_price_store_lookup
    ON catalog_schema.scheduled_product_pricings (merchant_id, store_id, product_id, unit_code, status, starts_at_tz, ends_at_tz)
    WHERE store_id IS NOT NULL;

-- =====================================================================
-- 11. Exclusion chong lich ACTIVE hai scope (btree_gist, gate ban)
--     store_id NULL va NOT NULL tach constraint de tranh lo NULL
--     khong bang nhau trong gist. DRAFT duoc chong; chi ACTIVE bi chan.
-- =====================================================================
DO $$
DECLARE
    n_overlap bigint;
    n_bad bigint;
    n_null_key bigint;
BEGIN
    BEGIN
        CREATE EXTENSION IF NOT EXISTS btree_gist;
    EXCEPTION WHEN OTHERS THEN
        RAISE NOTICE 'V5_145 btree_gist unavailable (%): exclusion SKIPPED, chi advisory lock + kiem tra ung dung o Commit 2b', SQLERRM;
        RETURN;
    END;

    SELECT count(*) INTO n_bad
    FROM catalog_schema.scheduled_product_pricings
    WHERE status = 'ACTIVE'
      AND (starts_at_tz IS NULL OR ends_at_tz IS NULL OR ends_at_tz <= starts_at_tz);
    SELECT count(*) INTO n_null_key
    FROM catalog_schema.scheduled_product_pricings
    WHERE status = 'ACTIVE' AND (product_id IS NULL OR unit_code IS NULL);
    SELECT count(*) INTO n_overlap
    FROM catalog_schema.scheduled_product_pricings a
    JOIN catalog_schema.scheduled_product_pricings b
      ON a.pricing_id < b.pricing_id
     AND a.merchant_id = b.merchant_id
     AND a.product_id = b.product_id
     AND a.unit_code = b.unit_code
     AND ((a.store_id IS NULL AND b.store_id IS NULL) OR a.store_id = b.store_id)
     AND a.starts_at_tz < b.ends_at_tz AND b.starts_at_tz < a.ends_at_tz
    WHERE a.status = 'ACTIVE' AND b.status = 'ACTIVE';

    IF n_bad > 0 OR n_overlap > 0 THEN
        RAISE NOTICE 'V5_145 exclusion SKIPPED: active_bad_range=%, active_overlap_pairs=%, active_null_key=% (Owner xu ly, khong auto-repair)',
            n_bad, n_overlap, n_null_key;
        RETURN;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ex_scheduled_price_merchant_scope'
                   AND conrelid = 'catalog_schema.scheduled_product_pricings'::regclass) THEN
        ALTER TABLE catalog_schema.scheduled_product_pricings
            ADD CONSTRAINT ex_scheduled_price_merchant_scope
            EXCLUDE USING gist (
                merchant_id WITH =, product_id WITH =, unit_code WITH =,
                tstzrange(starts_at_tz, ends_at_tz, '[)') WITH &&)
            WHERE (status = 'ACTIVE' AND store_id IS NULL);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ex_scheduled_price_store_scope'
                   AND conrelid = 'catalog_schema.scheduled_product_pricings'::regclass) THEN
        ALTER TABLE catalog_schema.scheduled_product_pricings
            ADD CONSTRAINT ex_scheduled_price_store_scope
            EXCLUDE USING gist (
                merchant_id WITH =, store_id WITH =, product_id WITH =, unit_code WITH =,
                tstzrange(starts_at_tz, ends_at_tz, '[)') WITH &&)
            WHERE (status = 'ACTIVE' AND store_id IS NOT NULL);
    END IF;
    RAISE NOTICE 'V5_145 exclusion constraints applied (active_null_key=% rows khong duoc bao ve boi exclusion)', n_null_key;
END $$;

-- =====================================================================
-- 12. pricing_change_audit append-only (khuon Category V5_137)
-- =====================================================================
CREATE TABLE IF NOT EXISTS catalog_schema.pricing_change_audit (
    audit_id varchar(255) PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    product_id varchar(255) NOT NULL,
    unit_code varchar(32) NOT NULL,
    price_tier varchar(32) NOT NULL
        CHECK (price_tier IN ('MERCHANT_BASE', 'STORE_BASE',
                              'MERCHANT_SCHEDULED', 'STORE_SCHEDULED')),
    action varchar(32) NOT NULL
        CHECK (action IN ('CREATE', 'UPDATE', 'ACTIVATE', 'CANCEL',
                          'EARLY_STOP', 'BULK', 'DELETE')),
    actor_membership_id varchar(255),
    context_type varchar(16),
    context_id varchar(255),
    old_price numeric(19, 4),
    new_price numeric(19, 4),
    currency_code varchar(3) NOT NULL DEFAULT 'VND',
    starts_at timestamptz,
    ends_at timestamptz,
    reason varchar(500),
    correlation_id varchar(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_pricing_audit_product_time
    ON catalog_schema.pricing_change_audit (merchant_id, product_id, unit_code, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_pricing_audit_actor_time
    ON catalog_schema.pricing_change_audit (actor_membership_id, created_at DESC);

CREATE OR REPLACE FUNCTION catalog_schema.reject_pricing_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Pricing audit is append-only'; END; $$;
DROP TRIGGER IF EXISTS pricing_audit_immutable ON catalog_schema.pricing_change_audit;
CREATE TRIGGER pricing_audit_immutable
    BEFORE UPDATE OR DELETE ON catalog_schema.pricing_change_audit
    FOR EACH ROW EXECUTE FUNCTION catalog_schema.reject_pricing_audit_mutation();

-- =====================================================================
-- 13. Seed PRICING_MANAGE + grant Owner (khuon V5_140)
-- =====================================================================
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-145-pricing-manage','PRICING_MANAGE','PRICING','MANAGE','POSADVANCE',
  'Quản lý giá bán của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now())
ON CONFLICT (code) DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('PRICING_MANAGE','MERCHANT','REDELEGABLE'),
                     ('PRICING_READ','MERCHANT','REDELEGABLE'))
             AS expected(code, permission_scope, grant_classification)
        LEFT JOIN authorization_schema.permissions p ON p.code = expected.code
        WHERE p.permission_id IS NULL
           OR p.status IS DISTINCT FROM 'ACTIVE'
           OR p.permission_scope IS DISTINCT FROM expected.permission_scope
           OR p.grant_classification IS DISTINCT FROM expected.grant_classification
    ) THEN
        RAISE EXCEPTION 'V5_145 pricing permission metadata conflict';
    END IF;
END $$;

-- GROUP_OWNER + V2_MERCHANT_OWNER (template onboarding Merchant doc
-- lap) nhan PRICING_MANAGE: backfill role hien huu + Merchant moi co
-- quyen ngay tu onboarding. Kich hoat lai link da co (bai hoc V5_125).
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_145_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code = 'PRICING_MANAGE'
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
          ON p.code = 'PRICING_MANAGE'
         AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
          AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
          AND r.initial_role = true AND r.status = 'ACTIVE') <> 2
    THEN
        RAISE EXCEPTION 'V5_145 Owner roles missing active PRICING_MANAGE grants';
    END IF;
    RAISE NOTICE 'V5_145 PRICING_MANAGE seeded + GROUP_OWNER/V2_MERCHANT_OWNER active grants asserted';
END $$;
