-- V5_137: Commit 1/7 Category đợt 1 (chuẩn hóa & tối ưu Category).
-- Kế hoạch đã khóa: KE_HOACH_TRIEN_KHAI_DOT1_CATEGORY.md mục 2 + 6.1.
--
-- Nội dung:
--  1. categories.owner_merchant_id = nguồn ownership DUY NHẤT (thay dòng
--     ownership/adopt trong bảng dùng chung merchant_categories_assignment).
--     Backfill CHỈ Category riêng (initial_category=false) từ dòng ownership
--     (merchant_id IS NOT NULL AND product_id IS NULL theo schema thật V5_61).
--  2. Dọn dòng adopt cũ: CHỈ dòng ownership trỏ Category SYSTEM. Tuyệt đối
--     không xóa dòng Product-Category canonical (product_id IS NOT NULL)
--     dùng chung bảng vật lý, không DROP/rename bảng.
--  3. CHECK ownership theo initial_category + partial unique code SYSTEM
--     lower(code) / Merchant (owner_merchant_id, lower(code)) + index đọc.
--  4. Bảng category_change_audit (additive, append-only) cho Commit 2b/2c.
--  5. Seed CATEGORY_MANAGE (MERCHANT/REDELEGABLE), SYSTEM_CATEGORY_READ /
--     SYSTEM_CATEGORY_MANAGE (SYSTEM/SYSTEM_ONLY) song song legacy
--     CATEGORY_CATALOG/CREATE/UPDATE/DELETE/MANAGEMENT/ADOPTION và
--     SYSTEM_CATEGORY_MANAGEMENT qua UAT; grant SYSTEM_ADMIN,
--     GROUP_OWNER, V2_MERCHANT_OWNER (template onboarding Merchant độc lập)
--     và assert grant ACTIVE.
--
-- Dữ liệu bẩn thì migration FAIL RÕ kèm số lượng, không đoán ownership,
-- không tự đổi mã: initial_category IS NULL, trùng mã SYSTEM/Merchant
-- không phân biệt hoa/thường, Category riêng thiếu/thừa ownership, dòng
-- ownership lẫn product_id hoặc trỏ Category không tồn tại. Audit dữ liệu
-- thật trước migration: NOT_RUN phía Muse (không có DB đích), Owner chạy
-- truy vấn audit trong báo cáo Commit 1 trước khi pull nếu muốn biết trước.
-- Additive: không sửa migration đã áp, không đụng Pricing/Media/Product.

SET LOCAL lock_timeout = '5s';

LOCK TABLE category_schema.categories,
           category_schema.merchant_categories_assignment,
           authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- 1. Cột ownership (nullable ở bước thêm; CHECK ở bước 5 khóa hai chiều).
ALTER TABLE category_schema.categories
    ADD COLUMN IF NOT EXISTS owner_merchant_id varchar(255);

-- 2. Kiểm tra dữ liệu bẩn TRƯỚC backfill/unique: fail rõ, không suy diễn.
DO $$
DECLARE
    null_initial bigint;
    mixed_rows bigint;
    orphan_ownership bigint;
    ambiguous_owner bigint;
    duplicate_system_code bigint;
    duplicate_merchant_code bigint;
BEGIN
    SELECT count(*) INTO null_initial
    FROM category_schema.categories
    WHERE initial_category IS NULL;
    IF null_initial > 0 THEN
        RAISE EXCEPTION 'V5_137 categories.initial_category IS NULL on % row(s); Owner must classify SYSTEM/MERCHANT before rerun', null_initial;
    END IF;

    -- Dòng vừa merchant_id vừa product_id không thuộc predicate ownership
    -- cũng không thuộc predicate Product-Category: mơ hồ, dừng để rà soát.
    SELECT count(*) INTO mixed_rows
    FROM category_schema.merchant_categories_assignment
    WHERE merchant_id IS NOT NULL AND product_id IS NOT NULL;
    IF mixed_rows > 0 THEN
        RAISE EXCEPTION 'V5_137 merchant_categories_assignment has % mixed ownership/product row(s) (merchant_id and product_id both set)', mixed_rows;
    END IF;

    SELECT count(*) INTO orphan_ownership
    FROM category_schema.merchant_categories_assignment a
    LEFT JOIN category_schema.categories c ON c.category_id = a.category_id
    WHERE a.merchant_id IS NOT NULL AND a.product_id IS NULL
      AND c.category_id IS NULL;
    IF orphan_ownership > 0 THEN
        RAISE EXCEPTION 'V5_137 % ownership row(s) point to a missing category', orphan_ownership;
    END IF;

    -- Category riêng phải có đúng MỘT Merchant sở hữu theo dòng ownership.
    -- Thiếu (0) hoặc nhiều Merchant (>1) đều không backfill đoán.
    SELECT count(*) INTO ambiguous_owner
    FROM category_schema.categories c
    WHERE c.initial_category = false
      AND (SELECT count(DISTINCT a.merchant_id)
           FROM category_schema.merchant_categories_assignment a
           WHERE a.category_id = c.category_id
             AND a.merchant_id IS NOT NULL AND a.product_id IS NULL) <> 1;
    IF ambiguous_owner > 0 THEN
        RAISE EXCEPTION 'V5_137 % merchant category row(s) without exactly one ownership merchant; resolve ownership before rerun', ambiguous_owner;
    END IF;

    SELECT count(*) INTO duplicate_system_code
    FROM (SELECT lower(code) AS code_key
          FROM category_schema.categories
          WHERE initial_category = true
          GROUP BY lower(code)
          HAVING count(*) > 1) dup;
    IF duplicate_system_code > 0 THEN
        RAISE EXCEPTION 'V5_137 % duplicate SYSTEM category code group(s) ignoring case; Owner must rename before rerun', duplicate_system_code;
    END IF;

    SELECT count(*) INTO duplicate_merchant_code
    FROM (SELECT a.merchant_id, lower(c.code) AS code_key
          FROM category_schema.categories c
          JOIN category_schema.merchant_categories_assignment a
            ON a.category_id = c.category_id
           AND a.merchant_id IS NOT NULL AND a.product_id IS NULL
          WHERE c.initial_category = false
          GROUP BY a.merchant_id, lower(c.code)
          HAVING count(*) > 1) dup;
    IF duplicate_merchant_code > 0 THEN
        RAISE EXCEPTION 'V5_137 % duplicate merchant category code group(s) within one owner ignoring case; Owner must rename before rerun', duplicate_merchant_code;
    END IF;
END $$;

-- 3. Backfill CHỈ Category riêng từ dòng ownership duy nhất đã kiểm chứng.
UPDATE category_schema.categories c
SET owner_merchant_id = a.merchant_id
FROM category_schema.merchant_categories_assignment a
WHERE a.category_id = c.category_id
  AND a.merchant_id IS NOT NULL AND a.product_id IS NULL
  AND c.initial_category = false;

-- Category SYSTEM không bao giờ có owner; nếu cột đã tồn tại từ trước với
-- giá trị lạ thì fail rõ thay vì âm thầm xóa.
DO $$
DECLARE
    system_with_owner bigint;
    merchant_without_owner bigint;
BEGIN
    SELECT count(*) INTO system_with_owner
    FROM category_schema.categories
    WHERE initial_category = true AND owner_merchant_id IS NOT NULL;
    IF system_with_owner > 0 THEN
        RAISE EXCEPTION 'V5_137 % SYSTEM category row(s) already carry owner_merchant_id', system_with_owner;
    END IF;

    SELECT count(*) INTO merchant_without_owner
    FROM category_schema.categories
    WHERE initial_category = false AND owner_merchant_id IS NULL;
    IF merchant_without_owner > 0 THEN
        RAISE EXCEPTION 'V5_137 % merchant category row(s) still missing owner_merchant_id after backfill', merchant_without_owner;
    END IF;
END $$;

-- 4. Dọn adopt cũ đúng predicate dòng ownership trỏ Category SYSTEM, có log
-- số lượng. Không đụng dòng Product-Category (product_id IS NOT NULL).
DO $$
DECLARE
    adopt_rows bigint;
BEGIN
    SELECT count(*) INTO adopt_rows
    FROM category_schema.merchant_categories_assignment a
    JOIN category_schema.categories c ON c.category_id = a.category_id
    WHERE a.merchant_id IS NOT NULL AND a.product_id IS NULL
      AND c.initial_category = true;
    RAISE NOTICE 'V5_137 removing % legacy category adopt row(s)', adopt_rows;

    DELETE FROM category_schema.merchant_categories_assignment a
    USING category_schema.categories c
    WHERE c.category_id = a.category_id
      AND a.merchant_id IS NOT NULL AND a.product_id IS NULL
      AND c.initial_category = true;
END $$;

-- 5. CHECK hai chiều + partial unique code + index đọc.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'chk_categories_owner_by_initial'
          AND conrelid = 'category_schema.categories'::regclass
    ) THEN
        ALTER TABLE category_schema.categories
            ADD CONSTRAINT chk_categories_owner_by_initial CHECK (
                (initial_category = true AND owner_merchant_id IS NULL)
                OR (initial_category = false AND owner_merchant_id IS NOT NULL)
            );
    END IF;
END $$;

CREATE UNIQUE INDEX uq_categories_system_code_lower
    ON category_schema.categories (lower(code))
    WHERE initial_category = true;

CREATE UNIQUE INDEX uq_categories_merchant_owner_code_lower
    ON category_schema.categories (owner_merchant_id, lower(code))
    WHERE initial_category = false;

CREATE INDEX idx_categories_initial_status_sort
    ON category_schema.categories (initial_category, status, sort_order);

-- Partial index đọc Category riêng của Merchant (POS + danh sách Merchant),
-- thay vai trò đọc ownership của index assignment cũ.
CREATE INDEX idx_categories_merchant_owner_status_sort
    ON category_schema.categories (owner_merchant_id, status, sort_order)
    WHERE initial_category = false;

-- Quan hệ Product-Category canonical trên bảng dùng chung: đếm/lọc theo
-- Category và tra theo Product, đúng predicate product_id IS NOT NULL.
-- Index (merchant_id, category_id) phần ownership đã có unique
-- uk_mca_merchant_category (V5_61) nên không tạo trùng.
CREATE INDEX idx_mca_product_category
    ON category_schema.merchant_categories_assignment (category_id, product_id)
    WHERE product_id IS NOT NULL;

CREATE INDEX idx_mca_product_lookup
    ON category_schema.merchant_categories_assignment (product_id, category_id)
    WHERE product_id IS NOT NULL;

-- 6. Audit thay đổi Category (mẫu RoleChangeAudit V5_13): ghi cùng
-- transaction ở Commit 2b/2c, append-only, không lưu tên sản phẩm tenant khác.
CREATE TABLE category_schema.category_change_audit (
    audit_id varchar(255) PRIMARY KEY,
    actor_membership_id varchar(255),
    actor_domain varchar(16) NOT NULL
        CHECK (actor_domain IN ('SYSTEM', 'CUSTOMER')),
    context_type varchar(16),
    context_id varchar(255),
    action varchar(32) NOT NULL
        CHECK (action IN ('CREATE', 'UPDATE', 'COPY_CUSTOMIZE',
                          'STATUS_CHANGE', 'REPLACE_AND_INACTIVATE')),
    category_id varchar(255) NOT NULL,
    replacement_category_id varchar(255),
    moved_product_count integer,
    reason varchar(500),
    before_state jsonb NOT NULL DEFAULT '{}',
    after_state jsonb NOT NULL DEFAULT '{}',
    correlation_id varchar(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_category_audit_category_time
    ON category_schema.category_change_audit (category_id, created_at DESC);
CREATE INDEX idx_category_audit_actor_time
    ON category_schema.category_change_audit (actor_membership_id, created_at DESC);
CREATE FUNCTION category_schema.reject_category_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Category audit is append-only'; END; $$;
CREATE TRIGGER category_audit_immutable
    BEFORE UPDATE OR DELETE ON category_schema.category_change_audit
    FOR EACH ROW EXECUTE FUNCTION category_schema.reject_category_audit_mutation();

-- 7. Seed quyền chuẩn mới, song song legacy qua UAT. Giữ nguyên
-- CATEGORY_READ (MERCHANT/REDELEGABLE), không đổi scope mã nào.
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-137-category-manage','CATEGORY_MANAGE','CATEGORY','MANAGE','POSADVANCE',
  'Quản lý danh mục sản phẩm của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now()),
 ('v5-137-system-category-read','SYSTEM_CATEGORY_READ','SYSTEM_CATEGORY','READ','POSADVANCE',
  'Xem danh mục hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-137-system-category-manage','SYSTEM_CATEGORY_MANAGE','SYSTEM_CATEGORY','MANAGE','POSADVANCE',
  'Quản lý danh mục hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now())
ON CONFLICT (code) DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('CATEGORY_READ','MERCHANT','REDELEGABLE'),
                     ('CATEGORY_MANAGE','MERCHANT','REDELEGABLE'),
                     ('SYSTEM_CATEGORY_READ','SYSTEM','SYSTEM_ONLY'),
                     ('SYSTEM_CATEGORY_MANAGE','SYSTEM','SYSTEM_ONLY'))
             AS expected(code, permission_scope, grant_classification)
        LEFT JOIN authorization_schema.permissions p ON p.code = expected.code
        WHERE p.permission_id IS NULL
           OR p.status IS DISTINCT FROM 'ACTIVE'
           OR p.permission_scope IS DISTINCT FROM expected.permission_scope
           OR p.grant_classification IS DISTINCT FROM expected.grant_classification
    ) THEN
        RAISE EXCEPTION 'V5_137 category permission metadata conflict';
    END IF;
END $$;

-- 8. Grant: SYSTEM_ADMIN nhận cặp SYSTEM; GROUP_OWNER + V2_MERCHANT_OWNER
-- nhận cặp Merchant. V2_MERCHANT_OWNER là template onboarding Merchant độc
-- lập (lockSystemMerchantOwnerRole gán trực tiếp role này) nên Merchant mới
-- nhận đủ CATEGORY_READ/MANAGE ngay từ onboarding. Kích hoạt lại link đã có
-- (bài học V5_125/V5_133) và assert ACTIVE sau migration.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_137_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('SYSTEM_CATEGORY_READ', 'SYSTEM_CATEGORY_MANAGE')
 AND p.permission_scope = 'SYSTEM' AND p.status = 'ACTIVE'
WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
  AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM'
  AND r.owner_id IS NULL AND r.status = 'ACTIVE'
  AND r.is_system_role = true
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_137_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('CATEGORY_READ', 'CATEGORY_MANAGE')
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
          ON p.code IN ('SYSTEM_CATEGORY_READ', 'SYSTEM_CATEGORY_MANAGE')
         AND p.permission_scope = 'SYSTEM' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
          AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM'
          AND r.owner_id IS NULL AND r.status = 'ACTIVE'
          AND r.is_system_role = true) <> 2
    THEN
        RAISE EXCEPTION 'V5_137 SYSTEM_ADMIN missing active SYSTEM_CATEGORY grants';
    END IF;

    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code IN ('CATEGORY_READ', 'CATEGORY_MANAGE')
         AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
          AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
          AND r.initial_role = true AND r.status = 'ACTIVE') <> 4
    THEN
        RAISE EXCEPTION 'V5_137 Owner roles missing active CATEGORY grants';
    END IF;
END $$;
