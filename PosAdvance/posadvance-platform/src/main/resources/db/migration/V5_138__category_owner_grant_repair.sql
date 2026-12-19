-- V5_138: sửa grant Category cho Owner (tiền lệ V5_125 grant repair).
--
-- Bối cảnh UAT 2026-12-19: GET /api/v1/categories?source=MERCHANT&
-- merchantId=<Merchant con> ở WorkingContext GROUP trả 403. Kiểm tra seed:
--   * CATEGORY_READ đã có từ trước (V5_13), scope/classification chuẩn hóa
--     MERCHANT/REDELEGABLE (V5_83/V5_112), grant GROUP_OWNER ở V5_112 và
--     V5_113 nhưng cả hai đều ON CONFLICT DO NOTHING: link đã bị tắt
--     (active=false) hoặc metadata lệch lúc đó thì grant không được cấp và
--     chỉ ghi NOTICE, không chặn migration.
--   * CATEGORY_MANAGE chỉ xuất hiện ở V5_137; V5_137 đã seed + cấp +
--     kích hoạt lại link cho GROUP_OWNER/V2_MERCHANT_OWNER kèm assert.
-- Migration này idempotent: đảm bảo hai mã chuẩn tồn tại đúng metadata
-- Owner đã chốt (MERCHANT/REDELEGABLE, không đổi scope) và grant của hai
-- Owner role đang ACTIVE, kể cả khi link bị tắt sau V5_137. Nếu Core chưa
-- restart để Flyway chạy V5_137/V5_138 thì Backend cũ vẫn chặn GROUP ở
-- service cũ (403) — bắt buộc restart Core sau khi pull.

SET LOCAL lock_timeout = '5s';

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- 1. Đảm bảo hai mã quyền chuẩn tồn tại (CATEGORY_READ có thể thiếu trên
-- DB dựng từ migration nếu V5_13/V5_83 chưa tạo được dòng này).
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-138-category-read','CATEGORY_READ','CATEGORY','READ','POSADVANCE',
  'Xem danh mục sản phẩm của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now()),
 ('v5-138-category-manage','CATEGORY_MANAGE','CATEGORY','MANAGE','POSADVANCE',
  'Quản lý danh mục sản phẩm của doanh nghiệp','ACTIVE','MERCHANT',true,'REDELEGABLE',now(),now())
ON CONFLICT (code) DO NOTHING;

-- 2. Sửa metadata lệch về đúng chuẩn Owner đã khóa ở kế hoạch Category
-- đợt 1 (scope MERCHANT, REDELEGABLE): scope NULL/khác làm
-- findOwnGroupRolePermissions lọc mất quyền ở context GROUP dù grant còn.
UPDATE authorization_schema.permissions
   SET status = 'ACTIVE',
       permission_scope = 'MERCHANT',
       delegable = true,
       grant_classification = 'REDELEGABLE',
       updated_at = now()
 WHERE code IN ('CATEGORY_READ', 'CATEGORY_MANAGE')
   AND (status IS DISTINCT FROM 'ACTIVE'
        OR permission_scope IS DISTINCT FROM 'MERCHANT'
        OR delegable IS DISTINCT FROM true
        OR grant_classification IS DISTINCT FROM 'REDELEGABLE');

-- 3. Cấp và kích hoạt lại grant cho GROUP_OWNER + V2_MERCHANT_OWNER
-- (cùng tiêu chí nhận diện role của V5_137, không cấp cho role khác).
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_138_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('CATEGORY_READ', 'CATEGORY_MANAGE')
 AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
  AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
  AND r.initial_role = true AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

-- 4. Assert: đủ 4 grant ACTIVE (2 role x READ/MANAGE), thiếu thì dừng
-- migration kèm thông báo rõ thay vì để UAT gặp 403 không rõ nguyên nhân.
DO $$
BEGIN
    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code IN ('CATEGORY_READ', 'CATEGORY_MANAGE')
         AND p.permission_scope = 'MERCHANT' AND p.status = 'ACTIVE'
         AND p.grant_classification = 'REDELEGABLE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
          AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
          AND r.initial_role = true AND r.status = 'ACTIVE') <> 4
    THEN
        RAISE EXCEPTION 'V5_138 Owner roles missing active CATEGORY grants';
    END IF;
END $$;
