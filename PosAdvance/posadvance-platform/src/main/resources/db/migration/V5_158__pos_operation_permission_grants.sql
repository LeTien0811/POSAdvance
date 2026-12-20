-- V5_158 (6B-1-BE): POS_OPERATION cho POS moi Dot 6B.
-- Kiem tra seed that tren HEAD 2051125: cac preset thu ngan/quan ly
-- (V5_85 PRESET_CASHIER/PRESET_STORE_MANAGER, V5_114
-- PRESET_SALES_CLERK) chua duoc gan POS_OPERATION; catalog/gio/
-- checkout moi deu doi ma nay tai Diem Kinh Doanh qua CartAccess.
-- Migration nay: (1) tao/chuan hoa ma POS_OPERATION scope STORE,
-- REDELEGABLE, ACTIVE; (2) cap + kich hoat lai cho preset thu
-- ngan/quan ly Diem va role chu (GROUP_OWNER/V2_MERCHANT_OWNER);
-- (3) cap cho role STORE hien huu da co ORDER_CREATE kem xac nhan
-- thanh toan (ORDER_PAYMENT_CONFIRM_OWN/ORDER_PAYMENT_CONFIRM) --
-- cung chuc nang ban + thu tien, khong mo rong sang role chi lap
-- don (PRESET_SALES_CLERK giu nguyen, khong cap). Role bi thu hoi
-- thu cong truoc day o nhom (3) khong bi kich hoat lai (DO NOTHING).
-- Khong gan role cho user, khong doi quyen khac.

SET LOCAL lock_timeout = '5s';

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, description, service_code,
     permission_scope, delegable, grant_classification, status,
     created_at, updated_at)
VALUES
    ('contract-pos_operation', 'POS_OPERATION', 'POS', 'OPERATION',
     'Vận hành bán hàng tại Điểm Kinh Doanh', 'POSADVANCE',
     'STORE', true, 'REDELEGABLE', 'ACTIVE', now(), now())
ON CONFLICT (code) DO UPDATE
SET permission_scope = 'STORE',
    delegable = true,
    grant_classification = 'REDELEGABLE',
    status = 'ACTIVE',
    updated_at = now();

-- (2) Preset thu ngan/quan ly Diem + role chu: cap va kich hoat lai.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_158_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p ON p.code = 'POS_OPERATION'
WHERE r.merchant_id IS NULL
  AND r.status = 'ACTIVE'
  AND r.code IN ('PRESET_CASHIER', 'PRESET_STORE_MANAGER',
                 'GROUP_OWNER', 'V2_MERCHANT_OWNER')
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

-- (3) Role STORE hien huu da ban + xac nhan thanh toan: chi them
-- khi chua co dong gan, khong kich hoat lai dong da bi thu hoi.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_158_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p ON p.code = 'POS_OPERATION'
WHERE r.status = 'ACTIVE'
  AND r.role_scope = 'STORE'
  AND EXISTS (
        SELECT 1
        FROM authorization_schema.role_permissions_assignment a
        JOIN authorization_schema.permissions granted
          ON granted.permission_id = a.permission_id
        WHERE a.role_id = r.role_id AND a.active
          AND granted.code = 'ORDER_CREATE')
  AND EXISTS (
        SELECT 1
        FROM authorization_schema.role_permissions_assignment a
        JOIN authorization_schema.permissions granted
          ON granted.permission_id = a.permission_id
        WHERE a.role_id = r.role_id AND a.active
          AND granted.code IN ('ORDER_PAYMENT_CONFIRM_OWN', 'ORDER_PAYMENT_CONFIRM'))
ON CONFLICT (role_id, permission_id) DO NOTHING;

DO $$
DECLARE
    preset_grants integer;
    store_role_grants integer;
    order_create_without_pos integer;
BEGIN
    SELECT count(*) INTO preset_grants
    FROM authorization_schema.business_roles r
    JOIN authorization_schema.role_permissions_assignment a
      ON a.role_id = r.role_id AND a.active
    JOIN authorization_schema.permissions p
      ON p.permission_id = a.permission_id AND p.code = 'POS_OPERATION'
    WHERE r.merchant_id IS NULL
      AND r.code IN ('PRESET_CASHIER', 'PRESET_STORE_MANAGER');

    SELECT count(*) INTO store_role_grants
    FROM authorization_schema.business_roles r
    JOIN authorization_schema.role_permissions_assignment a
      ON a.role_id = r.role_id AND a.active
    JOIN authorization_schema.permissions p
      ON p.permission_id = a.permission_id AND p.code = 'POS_OPERATION'
    WHERE r.role_scope = 'STORE' AND r.status = 'ACTIVE';

    SELECT count(*) INTO order_create_without_pos
    FROM authorization_schema.business_roles r
    WHERE r.status = 'ACTIVE' AND r.role_scope = 'STORE'
      AND EXISTS (
            SELECT 1
            FROM authorization_schema.role_permissions_assignment a
            JOIN authorization_schema.permissions granted
              ON granted.permission_id = a.permission_id
            WHERE a.role_id = r.role_id AND a.active
              AND granted.code = 'ORDER_CREATE')
      AND NOT EXISTS (
            SELECT 1
            FROM authorization_schema.role_permissions_assignment a
            JOIN authorization_schema.permissions granted
              ON granted.permission_id = a.permission_id
            WHERE a.role_id = r.role_id AND a.active
              AND granted.code = 'POS_OPERATION');

    RAISE NOTICE 'V5_158 POS_OPERATION: preset cashier/store-manager grants=% (ky vong 2), STORE role grants=%, STORE role co ORDER_CREATE nhung chua co POS_OPERATION=% (role chi lap don/thu hoi thu cong, quan tri cap tay neu can)',
        preset_grants, store_role_grants, order_create_without_pos;
END $$;
