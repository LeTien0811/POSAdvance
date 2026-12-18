-- V5_121: Permission theo chức năng cho Member (quyết định Owner 2026-12-18).
-- Mẫu tên: phạm vi + chức năng + mức quyền, viết hoa. MANAGE bao gồm READ
-- ở tầng kiểm tra; seed cấp cả hai cho SYSTEM_ADMIN, chỉ READ cho SYSTEM_AUDITOR.
-- MEMBER_READ/MEMBER_MANAGE phía customer scope BUSINESS, cấp cho GROUP_OWNER ở cuối migration.
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-121-system-member-read','SYSTEM_MEMBER_READ','SYSTEM_MEMBER','READ','POSADVANCE',
  'Xem danh sách và thông tin member toàn hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-121-system-member-manage','SYSTEM_MEMBER_MANAGE','SYSTEM_MEMBER','MANAGE','POSADVANCE',
  'Quản lý member toàn hệ thống','ACTIVE','SYSTEM',false,'SYSTEM_ONLY',now(),now()),
 ('v5-121-member-read','MEMBER_READ','MEMBER','READ','POSADVANCE',
  'Xem danh sách member trong phạm vi Group/Merchant/Store của actor','ACTIVE','BUSINESS',true,'REDELEGABLE',now(),now()),
 ('v5-121-member-manage','MEMBER_MANAGE','MEMBER','MANAGE','POSADVANCE',
  'Quản lý member trong phạm vi Group/Merchant/Store của actor','ACTIVE','BUSINESS',false,'PROTECTED',now(),now())
ON CONFLICT (code) DO NOTHING;

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_121_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('SYSTEM_MEMBER_READ','SYSTEM_MEMBER_MANAGE')
WHERE r.code = 'SYSTEM_ADMIN' AND r.role_scope = 'SYSTEM' AND r.merchant_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment x
                  WHERE x.role_id = r.role_id AND x.permission_id = p.permission_id);

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_121_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p ON p.code = 'SYSTEM_MEMBER_READ'
WHERE r.code = 'SYSTEM_AUDITOR' AND r.role_scope = 'SYSTEM' AND r.merchant_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment x
                  WHERE x.role_id = r.role_id AND x.permission_id = p.permission_id);

-- Cấp MEMBER_READ/MEMBER_MANAGE cho GROUP_OWNER (quyết định Owner 2026-12-18).
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_121_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('MEMBER_READ','MEMBER_MANAGE')
WHERE r.code = 'GROUP_OWNER' AND r.merchant_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment x
                  WHERE x.role_id = r.role_id AND x.permission_id = p.permission_id);
