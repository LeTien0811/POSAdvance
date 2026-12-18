-- V5_122: Permission đặc biệt cho Member (quyết định Owner 2026-12-18).
-- Mẫu Phạm vi + Chức năng + Quyền in hoa; tách mã riêng cho thao tác
-- rủi ro cao: đình chỉ và cấp lại mật khẩu, không gộp vào MANAGE.
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-122-system-member-suspend','SYSTEM_MEMBER_SUSPEND','SYSTEM_MEMBER','SUSPEND','POSADVANCE',
  'Đình chỉ member toàn hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-122-system-member-password-reset','SYSTEM_MEMBER_PASSWORD_RESET','SYSTEM_MEMBER','PASSWORD_RESET','POSADVANCE',
  'Cấp lại mật khẩu member toàn hệ thống qua email xác thực','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-122-member-suspend','MEMBER_SUSPEND','MEMBER','SUSPEND','POSADVANCE',
  'Đình chỉ member trong phạm vi Group/Merchant/Store của actor','ACTIVE','BUSINESS',false,'PROTECTED',now(),now()),
 ('v5-122-member-password-reset','MEMBER_PASSWORD_RESET','MEMBER','PASSWORD_RESET','POSADVANCE',
  'Cấp lại mật khẩu member trong phạm vi của actor qua email xác thực','ACTIVE','BUSINESS',false,'PROTECTED',now(),now())
ON CONFLICT (code) DO NOTHING;

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_122_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('SYSTEM_MEMBER_SUSPEND','SYSTEM_MEMBER_PASSWORD_RESET')
WHERE r.code = 'SYSTEM_ADMIN' AND r.role_scope = 'SYSTEM' AND r.merchant_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment x
                  WHERE x.role_id = r.role_id AND x.permission_id = p.permission_id);

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_122_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('MEMBER_SUSPEND','MEMBER_PASSWORD_RESET')
WHERE r.code = 'GROUP_OWNER' AND r.merchant_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment x
                  WHERE x.role_id = r.role_id AND x.permission_id = p.permission_id);
