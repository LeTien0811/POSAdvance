-- V5_133: Commit 1 customer role (KE_HOACH_CUSTOMER_ROLE muc 3, 9.1).
-- Seed MEMBER_ROLE_READ (BUSINESS/REDELEGABLE) va MEMBER_ROLE_MANAGE
-- (BUSINESS/PROTECTED, nhat quan MEMBER_MANAGE o V5_121), cap ca hai cho
-- GROUP_OWNER va V2_MERCHANT_OWNER. Giai doan chuyen doi backend/FE chap
-- nhan song song ROLE_DIRECTORY/ROLE_MANAGEMENT cu; migration nay khoa
-- duong vong cap ROLE_MANAGEMENT de lach PROTECTED cua ma moi.
-- Dong thoi seed V2_MERCHANT_OWNER con thieu (runtime onboarding Merchant
-- doc lap bat buoc role nay, truoc day chi co seed ngoai repo DATA-01).
-- Khong sua Permission Catalogue he thong, khong doi grant role khac.

SET LOCAL lock_timeout = '5s';

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, description, status,
     permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('v5-133-member-role-read','MEMBER_ROLE_READ','MEMBER_ROLE','READ','POSADVANCE',
  'Xem vai trò và quyền được phép xem trong phạm vi Group/Merchant/Store của actor','ACTIVE','BUSINESS',true,'REDELEGABLE',now(),now()),
 ('v5-133-member-role-manage','MEMBER_ROLE_MANAGE','MEMBER_ROLE','MANAGE','POSADVANCE',
  'Quản lý vai trò và phân quyền trong phạm vi Group/Merchant/Store của actor','ACTIVE','BUSINESS',false,'PROTECTED',now(),now())
ON CONFLICT (code) DO NOTHING;

-- Ma da ton tai tu nguon khac phai dung metadata chuan; sai thi dung
-- migration de ra soat, khong am tham sua catalogue.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM (VALUES ('MEMBER_ROLE_READ','REDELEGABLE',true),
                     ('MEMBER_ROLE_MANAGE','PROTECTED',false))
             AS expected(code, grant_classification, delegable)
        LEFT JOIN authorization_schema.permissions p ON p.code = expected.code
        WHERE p.permission_id IS NULL
           OR p.status IS DISTINCT FROM 'ACTIVE'
           OR p.permission_scope IS DISTINCT FROM 'BUSINESS'
           OR p.grant_classification IS DISTINCT FROM expected.grant_classification
           OR p.delegable IS DISTINCT FROM expected.delegable
    ) THEN
        RAISE EXCEPTION 'V5_133 MEMBER_ROLE permission metadata conflict';
    END IF;
END $$;

-- Khoa duong vong chuyen doi: ROLE_MANAGEMENT cu (V5_113, classification
-- NULL, fail-closed) khong duoc cap moi de lach PROTECTED cua
-- MEMBER_ROLE_MANAGE. Neu DB dich da nang no len REDELEGABLE thi ha ve
-- PROTECTED (chi Owner da xac minh cap moi duoc); assert cuoi cung bao
-- dam khong con REDELEGABLE sau migration.
UPDATE authorization_schema.permissions
SET grant_classification = 'PROTECTED', delegable = false, updated_at = now()
WHERE code = 'ROLE_MANAGEMENT' AND grant_classification = 'REDELEGABLE';

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM authorization_schema.permissions
        WHERE code = 'ROLE_MANAGEMENT' AND grant_classification = 'REDELEGABLE'
    ) THEN
        RAISE EXCEPTION 'V5_133 ROLE_MANAGEMENT redelegable bypass still open';
    END IF;
END $$;

-- Seed V2_MERCHANT_OWNER idempotent theo mau V5_112 (GROUP_OWNER):
-- role da co thi giu nguyen identity/grant, chi assert hop dong runtime
-- cua lockSystemMerchantOwnerRole; role moi tao thi nhan grant nghiep vu
-- MERCHANT/STORE/BUSINESS dang ACTIVE cua GROUP_OWNER (khong nhan quyen
-- scope GROUP/SYSTEM) de Merchant Owner doc lap van hanh duoc ngay sau
-- onboarding tren DB fresh chi tu migration.
DO $$
DECLARE
    owner_role authorization_schema.business_roles%ROWTYPE;
    group_owner authorization_schema.business_roles%ROWTYPE;
    baseline_role_id CONSTANT text := 'v5-133-v2-merchant-owner';
    newly_created boolean := false;
BEGIN
    SELECT * INTO group_owner FROM authorization_schema.business_roles
    WHERE code = 'GROUP_OWNER' AND merchant_id IS NULL;
    IF NOT FOUND
       OR group_owner.role_scope IS DISTINCT FROM 'GROUP'
       OR group_owner.owner_scope IS DISTINCT FROM 'SYSTEM'
       OR group_owner.owner_id IS NOT NULL
       OR group_owner.initial_role IS DISTINCT FROM true
       OR group_owner.status IS DISTINCT FROM 'ACTIVE'
    THEN
        RAISE EXCEPTION 'V5_133 GROUP_OWNER bootstrap contract missing';
    END IF;

    SELECT * INTO owner_role FROM authorization_schema.business_roles
    WHERE code = 'V2_MERCHANT_OWNER' AND merchant_id IS NULL;
    IF NOT FOUND THEN
        IF EXISTS (SELECT 1 FROM authorization_schema.business_roles
                   WHERE upper(code) = 'V2_MERCHANT_OWNER' OR role_id = baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment WHERE role_id = baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.role_permissions WHERE role_id = baseline_role_id)
           OR EXISTS (SELECT 1 FROM membership_schema.member_working_context WHERE role_id = baseline_role_id)
           OR EXISTS (SELECT 1 FROM membership_schema.membership_roles_assignment WHERE role_id = baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.membership_roles WHERE role_id = baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.merchant_roles_assignment WHERE role_id = baseline_role_id)
        THEN
            RAISE EXCEPTION 'V5_133 V2_MERCHANT_OWNER identity already reserved or referenced';
        END IF;
        INSERT INTO authorization_schema.business_roles
            (role_id, code, name, description, role_scope, owner_scope, initial_role,
             status, is_system_role, system_assignable, version, created_at, updated_at)
        VALUES (baseline_role_id, 'V2_MERCHANT_OWNER', 'Chủ doanh nghiệp',
                'Vai trò khởi tạo chủ Merchant độc lập', 'MERCHANT', 'SYSTEM', true,
                'ACTIVE', false, false, 0, now(), now())
        RETURNING * INTO owner_role;
        newly_created := true;
    END IF;
    IF owner_role.role_scope IS DISTINCT FROM 'MERCHANT'
       OR owner_role.owner_scope IS DISTINCT FROM 'SYSTEM'
       OR owner_role.status IS DISTINCT FROM 'ACTIVE'
       OR owner_role.initial_role IS DISTINCT FROM true
       OR owner_role.owner_id IS NOT NULL OR owner_role.merchant_id IS NOT NULL
    THEN
        RAISE EXCEPTION 'V5_133 existing V2_MERCHANT_OWNER violates bootstrap contract';
    END IF;

    IF newly_created THEN
        INSERT INTO authorization_schema.role_permissions_assignment
            (role_permission_id, role_id, permission_id, active, created_at, created_by)
        SELECT gen_random_uuid()::text, owner_role.role_id, p.permission_id, true, now(), 'V5_133_SEED'
        FROM authorization_schema.role_permissions_assignment link
        JOIN authorization_schema.permissions p
          ON p.permission_id = link.permission_id AND p.status = 'ACTIVE'
         AND p.permission_scope IN ('MERCHANT', 'STORE', 'BUSINESS')
        WHERE link.role_id = group_owner.role_id AND link.active = true
        ON CONFLICT (role_id, permission_id) DO NOTHING;
    END IF;
END $$;

-- Cap MEMBER_ROLE_READ/MANAGE cho ca hai Owner; kich hoat lai link da co
-- (bai hoc V5_125) va assert grant ACTIVE sau migration.
INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_at, created_by)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, true, now(), 'V5_133_SEED'
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.code IN ('MEMBER_ROLE_READ', 'MEMBER_ROLE_MANAGE')
 AND p.permission_scope = 'BUSINESS' AND p.status = 'ACTIVE'
WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
  AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
  AND r.initial_role = true AND r.status = 'ACTIVE'
ON CONFLICT (role_id, permission_id) DO UPDATE SET active = true;

DO $$
BEGIN
    IF (SELECT count(*)
        FROM authorization_schema.business_roles r
        JOIN authorization_schema.permissions p
          ON p.code IN ('MEMBER_ROLE_READ', 'MEMBER_ROLE_MANAGE')
         AND p.permission_scope = 'BUSINESS' AND p.status = 'ACTIVE'
        JOIN authorization_schema.role_permissions_assignment a
          ON a.role_id = r.role_id AND a.permission_id = p.permission_id AND a.active = true
        WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER') AND r.merchant_id IS NULL
          AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL
          AND r.initial_role = true AND r.status = 'ACTIVE') <> 4
    THEN
        RAISE EXCEPTION 'V5_133 Owner roles missing active MEMBER_ROLE grants';
    END IF;
END $$;
