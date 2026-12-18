-- V5_119: Seed vai trò hệ thống SYSTEM_ADMIN / SYSTEM_AUDITOR cho System Bootstrap.
-- Bối cảnh: V5_65 tạo hai slot khởi tạo INITIAL_SYSTEM_ADMIN / INITIAL_REVIEWER và
-- SystemAuthorizationAdapter.assignInitialBootstrapSystemRole yêu cầu Business Role
-- code SYSTEM_ADMIN hoặc SYSTEM_AUDITOR với role_scope='SYSTEM', owner_scope='SYSTEM',
-- status='ACTIVE', nhưng chưa migration nào seed hai role này. Trên DB trắng, claim
-- bootstrap luôn thất bại 409 "Thiếu vai trò hệ thống chuẩn ACTIVE trong catalog".
-- Migration này seed role + grant để DB mới tự đủ, không cần insert tay.
--
-- Permission:
-- - SYSTEM_ROLE_MANAGEMENT là mã consumer thật (SystemAuthorizationAdapter.
--   requireRoleAdministration, ViewActionCatalogue) nhưng chưa được seed; seed tại đây
--   với scope SYSTEM, classification SYSTEM_ONLY (không ủy quyền cho nghiệp vụ).
-- - SYSTEM_ADMIN nhận mọi permission scope SYSTEM đang ACTIVE trừ SERVICE_ONLY
--   (machine worker execute/publish/claim/heartbeat/result/reconcile là của service,
--   không cấp cho người). Bao gồm machine.* SYSTEM_ONLY và SYSTEM_UNIT_MANAGEMENT (V5_72
--   từng grant cho SYSTEM_ADMIN nhưng role chưa tồn tại nên grant đó không có hiệu lực).
-- - SYSTEM_AUDITOR chỉ nhận quyền đọc/giám sát: mã kết thúc .read/.observe/.monitor
--   và machine.membership.read; không có quyền thay đổi trạng thái.
-- Không seed permission mới nào khác, không đụng role/preset nghiệp vụ, không gán role
-- cho bất kỳ user nào (việc gán vẫn qua bootstrap slot hoặc System Role administration).
-- Idempotent: chạy lại không nhân đôi, không hồi sinh grant đã thu hồi (active=false
-- được giữ nguyên và kiểm tra cuối migration sẽ báo lỗi để rà soát thủ công).

SET LOCAL lock_timeout = '5s';

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

-- 1. Permission hệ thống có consumer thật nhưng chưa từng được seed.
-- Nguồn consumer (kiểm chứng trên integration/wp03-final-20261218-r3):
-- - SystemMembershipController: SYSTEM_ACCESS_MANAGE (quản lý người dùng hệ thống)
-- - SystemPlatformController: PLATFORM_DASHBOARD_VIEW, MERCHANT_VIEW_ALL,
--   MERCHANT_STATUS_MANAGE, POLICY_MANAGE, POLICY_APPROVE, POLICY_PUBLISH,
--   SYSTEM_AUDIT_READ / PLATFORM_AUDIT_VIEW
-- - PlatformSettingController: PLATFORM_CONFIG_MANAGE
-- - SupportAccessController: SYSTEM_SUPPORT_ACCESS, SYSTEM_SUPPORT_APPROVE
-- - SystemAuthorizationAdapter + ViewActionCatalogue: SYSTEM_ROLE_MANAGEMENT,
--   SYSTEM_CATEGORY_MANAGEMENT (danh mục mẫu cấp hệ thống), SYSTEM_GROUP_MANAGEMENT,
--   SYSTEM_MERCHANT_MANAGEMENT, machine.data_policy.manage
-- Tất cả scope SYSTEM, classification SYSTEM_ONLY (không ủy quyền cho nghiệp vụ
-- Group/Merchant/Store). PRODUCT_TEMPLATE_*/PRICING_SYSTEM_UPDATE/CATEGORY_MANAGEMENT
-- đã seed ở scope MERCHANT (V5_83/V5_112, cấp cho GROUP_OWNER) nên không đổi scope tại
-- đây để tránh phá grant hiện hữu; quản trị mẫu sản phẩm qua System Portal cần quyết
-- định riêng về scope nếu muốn tách khỏi Merchant context.
CREATE TEMP TABLE v5_119_system_permissions (
    code varchar(255) PRIMARY KEY,
    resource varchar(255) NOT NULL,
    action varchar(255) NOT NULL,
    description text NOT NULL
) ON COMMIT DROP;

INSERT INTO v5_119_system_permissions VALUES
 ('SYSTEM_ACCESS_MANAGE','SYSTEM_MEMBERSHIP','MANAGE','Quản lý thành viên và quyền truy cập hệ thống'),
 ('SYSTEM_ROLE_MANAGEMENT','SYSTEM_ROLE','MANAGEMENT','Quản trị vai trò hệ thống cấp nền tảng'),
 ('SYSTEM_CATEGORY_MANAGEMENT','SYSTEM_CATEGORY','MANAGEMENT','Quản trị danh mục mẫu cấp hệ thống'),
 ('SYSTEM_GROUP_MANAGEMENT','GROUP','MANAGEMENT','Quản trị Group cấp hệ thống'),
 ('SYSTEM_MERCHANT_MANAGEMENT','MERCHANT','MANAGEMENT','Quản trị Merchant cấp hệ thống'),
 ('SYSTEM_AUDIT_READ','SYSTEM_AUDIT','READ','Đọc nhật ký kiểm toán hệ thống'),
 ('PLATFORM_AUDIT_VIEW','PLATFORM_AUDIT','VIEW','Xem nhật ký kiểm toán nền tảng'),
 ('PLATFORM_DASHBOARD_VIEW','PLATFORM','DASHBOARD_VIEW','Xem tổng quan vận hành nền tảng'),
 ('PLATFORM_CONFIG_MANAGE','PLATFORM_SETTING','MANAGE','Quản trị cấu hình nền tảng'),
 ('MERCHANT_VIEW_ALL','MERCHANT','VIEW_ALL','Xem danh sách Merchant toàn hệ thống'),
 ('MERCHANT_STATUS_MANAGE','MERCHANT','STATUS_MANAGE','Đình chỉ/khôi phục Merchant cấp hệ thống'),
 ('POLICY_MANAGE','POLICY','MANAGE','Quản lý chính sách nền tảng'),
 ('POLICY_APPROVE','POLICY','APPROVE','Phê duyệt chính sách nền tảng'),
 ('POLICY_PUBLISH','POLICY','PUBLISH','Công bố chính sách nền tảng'),
 ('SYSTEM_SUPPORT_ACCESS','SUPPORT_REQUEST','ACCESS','Truy cập hỗ trợ Merchant có kiểm soát'),
 ('SYSTEM_SUPPORT_APPROVE','SUPPORT_REQUEST','APPROVE','Phê duyệt yêu cầu truy cập hỗ trợ'),
 ('machine.data_policy.manage','MACHINE_DATA_POLICY','MANAGE','Quản trị chính sách dữ liệu AI');

INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
SELECT 'v5-119-' || lower(replace(code, '.', '-')), code, resource, action,
       'POSADVANCE', description, 'ACTIVE', 'SYSTEM', false, 'SYSTEM_ONLY', now(), now()
FROM v5_119_system_permissions
ON CONFLICT (code) DO NOTHING;

DO $$
DECLARE
    conflict_codes text;
BEGIN
    SELECT string_agg(p.code, ', ' ORDER BY p.code) INTO conflict_codes
    FROM v5_119_system_permissions s
    LEFT JOIN authorization_schema.permissions p ON p.code = s.code
    WHERE p.permission_id IS NULL
       OR p.status IS DISTINCT FROM 'ACTIVE'
       OR p.permission_scope IS DISTINCT FROM 'SYSTEM'
       OR p.grant_classification IS DISTINCT FROM 'SYSTEM_ONLY';
    IF conflict_codes IS NOT NULL THEN
        RAISE EXCEPTION 'V5_119 system permission metadata conflict: %', conflict_codes;
    END IF;
END $$;

-- 2. Hai System Role chuẩn cho bootstrap. owner_scope='SYSTEM' là điều kiện bắt buộc
--    của SystemAuthorizationAdapter.requireSystemRole và effectiveSystemPermissions.
INSERT INTO authorization_schema.business_roles
    (role_id, code, name, description, role_scope, owner_scope, owner_id, initial_role,
     is_system_role, system_assignable, status, version, created_at, updated_at, created_by)
VALUES
    ('system-admin', 'SYSTEM_ADMIN', 'Quản trị hệ thống',
     'Vai trò quản trị nền tảng, gán qua slot INITIAL_SYSTEM_ADMIN',
     'SYSTEM', 'SYSTEM', NULL, false, true, true, 'ACTIVE', 0, now(), now(), 'V5_119_SEED'),
    ('system-auditor', 'SYSTEM_AUDITOR', 'Kiểm toán hệ thống',
     'Vai trò kiểm toán nền tảng chỉ đọc, gán qua slot INITIAL_REVIEWER',
     'SYSTEM', 'SYSTEM', NULL, false, true, true, 'ACTIVE', 0, now(), now(), 'V5_119_SEED')
ON CONFLICT (code) WHERE merchant_id IS NULL DO NOTHING;

DO $$
DECLARE
    conflict_codes text;
BEGIN
    -- Role đã tồn tại từ trước (insert tay) phải khớp hợp đồng, không tự sửa lặng lẽ.
    SELECT string_agg(r.code, ', ' ORDER BY r.code) INTO conflict_codes
    FROM authorization_schema.business_roles r
    WHERE r.merchant_id IS NULL
      AND r.code IN ('SYSTEM_ADMIN', 'SYSTEM_AUDITOR')
      AND (r.role_scope IS DISTINCT FROM 'SYSTEM'
           OR r.owner_scope IS DISTINCT FROM 'SYSTEM'
           OR r.owner_id IS NOT NULL
           OR r.status IS DISTINCT FROM 'ACTIVE'
           OR r.is_system_role IS DISTINCT FROM true);
    IF conflict_codes IS NOT NULL THEN
        RAISE EXCEPTION 'V5_119 existing system role contract conflict: %', conflict_codes;
    END IF;
    IF (SELECT count(*) FROM authorization_schema.business_roles
        WHERE merchant_id IS NULL AND code IN ('SYSTEM_ADMIN', 'SYSTEM_AUDITOR')
          AND role_scope = 'SYSTEM' AND owner_scope = 'SYSTEM' AND status = 'ACTIVE') <> 2 THEN
        RAISE EXCEPTION 'V5_119 system role seed incomplete';
    END IF;
END $$;

-- 3. Grant cho SYSTEM_ADMIN: mọi permission SYSTEM ACTIVE trừ SERVICE_ONLY.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_119_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.permission_scope = 'SYSTEM'
 AND p.status = 'ACTIVE'
 AND p.grant_classification IS DISTINCT FROM 'SERVICE_ONLY'
WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
  AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM' AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- 4. Grant cho SYSTEM_AUDITOR: chỉ đọc/giám sát.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_119_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.permission_scope = 'SYSTEM'
 AND p.status = 'ACTIVE'
 AND p.grant_classification IS DISTINCT FROM 'SERVICE_ONLY'
 AND (p.code LIKE '%.read' OR p.code LIKE '%.observe' OR p.code LIKE '%.monitor'
      OR p.code IN ('SYSTEM_AUDIT_READ','PLATFORM_AUDIT_VIEW','PLATFORM_DASHBOARD_VIEW','MERCHANT_VIEW_ALL'))
WHERE r.code = 'SYSTEM_AUDITOR' AND r.merchant_id IS NULL
  AND r.role_scope = 'SYSTEM' AND r.owner_scope = 'SYSTEM' AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- 5. Kiểm tra cuối: grant bắt buộc phải active; grant đã thu hồi không tự hồi sinh.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.role_permissions_assignment l
          ON l.role_id = r.role_id AND l.active
        JOIN authorization_schema.permissions p
          ON p.permission_id = l.permission_id AND p.code = 'SYSTEM_ROLE_MANAGEMENT'
        WHERE r.code = 'SYSTEM_ADMIN' AND r.merchant_id IS NULL
    ) THEN
        RAISE EXCEPTION 'V5_119 SYSTEM_ADMIN missing active SYSTEM_ROLE_MANAGEMENT grant';
    END IF;
    IF EXISTS (
        SELECT 1
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.role_permissions_assignment l
          ON l.role_id = r.role_id AND l.active
        JOIN authorization_schema.permissions p ON p.permission_id = l.permission_id
        WHERE r.code IN ('SYSTEM_ADMIN', 'SYSTEM_AUDITOR') AND r.merchant_id IS NULL
          AND p.grant_classification = 'SERVICE_ONLY'
    ) THEN
        RAISE EXCEPTION 'V5_119 system role must not hold SERVICE_ONLY permission';
    END IF;
END $$;
