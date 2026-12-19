-- =====================================================================
-- Dot 4 Pricing Commit 2a: TIMESTAMPTZ canonical cho lich gia +
-- dirty-data gate lap lai (V5_145 muc 7/9).
--
-- Boi canh: Commit 2a chuyen entity ScheduledProductPricing sang
-- Instant tren cot starts_at_tz/ends_at_tz; cot cu starts_at/ends_at
-- (LocalDateTime NOT NULL) giu song song, entity dong bo hai chieu
-- theo Asia/Ho_Chi_Minh toi commit don sau Owner UAT sach. Migration
-- nay chi lam phan an toan/idempotent:
--   1. Backfill tz con thieu tu cot cu AT TIME ZONE
--      'Asia/Ho_Chi_Minh' (khong cast ngam UTC, khong lech 7 tieng).
--   2. Doi soat lech canonical vs cot cu: chi NOTICE so luong, khong
--      ghi de du lieu that (entity dong bo canonical thang o lan ghi
--      tiep theo; Owner doi soat neu NOTICE > 0).
--   3. SET NOT NULL starts_at_tz/ends_at_tz chi khi sau backfill
--      khong con NULL va khong co khoang ban ends<=starts; du lieu
--      ban thi SKIPPED + NOTICE, khong ep, khong auto-repair.
--   4. CHECK khoang tz va NOT NULL product_id/unit_code ba bang gia:
--      gate lap lai nhu V5_145, chi dat khi sach tung bang.
-- Khong DROP cot/bang cu, khong doi schema, khong FK xuyen module.
-- =====================================================================

-- 1. Backfill TIMESTAMPTZ con thieu tu gio tuong Asia/Ho_Chi_Minh.
UPDATE catalog_schema.scheduled_product_pricings
SET starts_at_tz = starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh',
    ends_at_tz = ends_at AT TIME ZONE 'Asia/Ho_Chi_Minh'
WHERE starts_at_tz IS NULL OR ends_at_tz IS NULL;

-- 2. Doi soat: canonical lech cot cu (chi bao so luong).
DO $$
DECLARE
    n_mismatch bigint;
    n_missing bigint;
    n_bad_range bigint;
BEGIN
    SELECT count(*) INTO n_mismatch
    FROM catalog_schema.scheduled_product_pricings
    WHERE starts_at_tz <> starts_at AT TIME ZONE 'Asia/Ho_Chi_Minh'
       OR ends_at_tz <> ends_at AT TIME ZONE 'Asia/Ho_Chi_Minh';
    SELECT count(*) INTO n_missing
    FROM catalog_schema.scheduled_product_pricings
    WHERE starts_at_tz IS NULL OR ends_at_tz IS NULL;
    SELECT count(*) INTO n_bad_range
    FROM catalog_schema.scheduled_product_pricings
    WHERE ends_at_tz <= starts_at_tz;
    RAISE NOTICE 'V5_146 scheduled tz reconcile: mismatch_vs_legacy=%, missing_tz=%, ends_at_tz<=starts_at_tz=% (khong ghi de, Owner doi soat neu > 0)',
        n_mismatch, n_missing, n_bad_range;
END $$;

-- 3. NOT NULL tz + CHECK khoang, gate du lieu ban.
DO $$
DECLARE
    n_missing bigint;
    n_bad_range bigint;
BEGIN
    SELECT count(*) INTO n_missing
    FROM catalog_schema.scheduled_product_pricings
    WHERE starts_at_tz IS NULL OR ends_at_tz IS NULL;
    SELECT count(*) INTO n_bad_range
    FROM catalog_schema.scheduled_product_pricings
    WHERE ends_at_tz <= starts_at_tz;

    IF n_missing = 0 AND n_bad_range = 0 THEN
        ALTER TABLE catalog_schema.scheduled_product_pricings
            ALTER COLUMN starts_at_tz SET NOT NULL;
        ALTER TABLE catalog_schema.scheduled_product_pricings
            ALTER COLUMN ends_at_tz SET NOT NULL;
        RAISE NOTICE 'V5_146 NOT NULL starts_at_tz/ends_at_tz applied';
    ELSE
        RAISE NOTICE 'V5_146 NOT NULL starts_at_tz/ends_at_tz SKIPPED: missing_tz=%, bad_range=% (Owner xu ly, khong ep)',
            n_missing, n_bad_range;
    END IF;

    IF n_bad_range = 0 AND NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'ck_scheduled_pricing_range_tz'
          AND conrelid = 'catalog_schema.scheduled_product_pricings'::regclass
    ) THEN
        ALTER TABLE catalog_schema.scheduled_product_pricings
            ADD CONSTRAINT ck_scheduled_pricing_range_tz
            CHECK (ends_at_tz IS NULL OR starts_at_tz < ends_at_tz);
        RAISE NOTICE 'V5_146 scheduled tz range CHECK applied';
    ELSE
        RAISE NOTICE 'V5_146 scheduled tz range CHECK SKIPPED (da co hoac bad_range=%)', n_bad_range;
    END IF;
END $$;

-- 4. NOT NULL product_id/unit_code ba bang gia: gate tung bang,
--    chi dat khi khong con dong chua anh xa (khong ep khi ban).
DO $$
DECLARE
    tbl text;
    n_null bigint;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'merchant_product_base_prices',
        'store_product_base_prices',
        'scheduled_product_pricings']
    LOOP
        EXECUTE format(
            'SELECT count(*) FROM catalog_schema.%I WHERE product_id IS NULL OR unit_code IS NULL',
            tbl) INTO n_null;
        IF n_null = 0 THEN
            EXECUTE format(
                'ALTER TABLE catalog_schema.%I ALTER COLUMN product_id SET NOT NULL', tbl);
            EXECUTE format(
                'ALTER TABLE catalog_schema.%I ALTER COLUMN unit_code SET NOT NULL', tbl);
            RAISE NOTICE 'V5_146 NOT NULL product_id/unit_code applied on %', tbl;
        ELSE
            RAISE NOTICE 'V5_146 NOT NULL product_id/unit_code SKIPPED on %: % unmapped row(s) (Owner xu ly)',
                tbl, n_null;
        END IF;
    END LOOP;
END $$;
