-- V5_125: Khôi phục grant quản lý member cho SYSTEM_ADMIN.
-- V5_121 đã seed SYSTEM_MEMBER_READ/MANAGE và cấp cả hai cho SYSTEM_ADMIN,
-- nhưng DB hiện hữu có thể đã mất grant MANAGE (assignment bị deactivate khi
-- sửa role qua catalogue) khiến GET chi tiết qua được nhờ READ còn
-- PUT basic-info bị PermissionAspect chặn 403 PERMISSION_DENIED.
-- SYSTEM_ADMIN là role nền tảng hard-lock: nhận mọi permission scope SYSTEM
-- đang ACTIVE (hợp đồng V5_119), nên migration này kích hoạt lại permission
-- và assignment của bộ mã member hệ thống, không tạo mã mới.

UPDATE authorization_schema.permissions
SET status = 'ACTIVE', updated_at = now()
WHERE code IN ('SYSTEM_MEMBER_READ', 'SYSTEM_MEMBER_MANAGE',
               'SYSTEM_MEMBER_SUSPEND', 'SYSTEM_MEMBER_PASSWORD_RESET')
  AND permission_scope = 'SYSTEM'
  AND status IS DISTINCT FROM 'ACTIVE';

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_125_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('SYSTEM_MEMBER_READ', 'SYSTEM_MEMBER_MANAGE',
                'SYSTEM_MEMBER_SUSPEND', 'SYSTEM_MEMBER_PASSWORD_RESET')
 AND p.permission_scope = 'SYSTEM'
 AND p.status = 'ACTIVE'
WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
  AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM' AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code = 'SYSTEM_MEMBER_MANAGE' AND p.permission_scope = 'SYSTEM'
        LEFT JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
          AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM' AND r.status = 'ACTIVE'
          AND (p.status IS DISTINCT FROM 'ACTIVE' OR a.role_permission_id IS NULL)
    ) THEN
        RAISE EXCEPTION 'V5_125 SYSTEM_ADMIN missing active SYSTEM_MEMBER_MANAGE grant';
    END IF;
END $$;
