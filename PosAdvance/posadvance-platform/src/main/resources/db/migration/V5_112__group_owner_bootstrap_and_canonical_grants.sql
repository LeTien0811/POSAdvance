-- WP-03-RBAC-FINAL / verified bootstrap slice (48bb348).
-- MEM-06 and IAM-RBAC-04: restore the missing Group Owner system-owned
-- initial role without requiring unversioned local DATA-01 seed scripts.
-- Existing valid role identity and active/inactive assignments are preserved.
-- V5_77/82/83/84/105 remain the authority for delegation classifications.
-- The 6 compatibility/baseline permissions below are owner-only bootstrap
-- grants; newly inserted rows deliberately remain unclassified for delegation.
-- CATEGORY/PRODUCT_MANAGEMENT are existing, enforced legacy umbrella actions
-- explicitly present in GRADUATION-10. Keep them only for Owner compatibility
-- while status-changing mutation endpoints are reconciled; do not grant them
-- to presets or infer equivalence from canonical read/create/update alone.
-- This migration is not a blanket catalogue completion.

SET LOCAL lock_timeout = '5s';

LOCK TABLE authorization_schema.business_roles,
           authorization_schema.permissions,
           authorization_schema.role_permissions_assignment
IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE wp03_owner_baseline (
    code varchar(255) PRIMARY KEY,
    resource varchar(255) NOT NULL,
    action varchar(255) NOT NULL,
    service_code varchar(255) NOT NULL,
    permission_scope varchar(20) NOT NULL,
    description text NOT NULL
) ON COMMIT DROP;

INSERT INTO wp03_owner_baseline VALUES
 ('GROUP_DIRECTORY','GROUP','DIRECTORY','POSADVANCE','GROUP','Tra cứu Group và đơn vị trực thuộc'),
 ('GROUP_MANAGEMENT','GROUP','MANAGEMENT','POSADVANCE','GROUP','Quản lý cấu hình Group'),
 ('MERCHANT_OVERVIEW','MERCHANT','OVERVIEW','MERCHANT_SERVICE','MERCHANT','Xem tổng quan đơn vị kinh doanh'),
 ('STORE_OVERVIEW','STORE','OVERVIEW','STORE_SERVICE','STORE','Xem tổng quan cửa hàng'),
 ('CATEGORY_MANAGEMENT','CATEGORY','MANAGEMENT','CATALOG_SERVICE','MERCHANT','Quản lý danh mục sản phẩm'),
 ('PRODUCT_MANAGEMENT','PRODUCT','MANAGEMENT','CATALOG_SERVICE','MERCHANT','Quản lý sản phẩm');

INSERT INTO authorization_schema.permissions
    (permission_id,code,resource,action,service_code,description,status,
     permission_scope,delegable,grant_classification,created_at,updated_at)
SELECT 'wp03-owner-' || lower(code),code,resource,action,service_code,description,
       'ACTIVE',permission_scope,false,NULL,now(),now()
FROM wp03_owner_baseline
ON CONFLICT (code) DO NOTHING;

DO $$
DECLARE
    owner_role authorization_schema.business_roles%ROWTYPE;
    baseline_role_id CONSTANT text := 'iam-rbac-04-group-owner';
BEGIN
    -- Reject rather than silently repair existing metadata or resurrect rows.
    IF EXISTS (
        SELECT 1 FROM wp03_owner_baseline b
        LEFT JOIN authorization_schema.permissions p ON p.code=b.code
        WHERE p.permission_id IS NULL
           OR p.status IS DISTINCT FROM 'ACTIVE'
           OR p.resource IS DISTINCT FROM b.resource
           OR p.action IS DISTINCT FROM b.action
           OR p.permission_scope IS DISTINCT FROM b.permission_scope
           OR p.grant_classification IN ('SYSTEM_ONLY','SERVICE_ONLY')
    ) THEN
        RAISE EXCEPTION 'WP03 owner baseline contains conflicting permission metadata';
    END IF;

    SELECT * INTO owner_role FROM authorization_schema.business_roles
    WHERE code='GROUP_OWNER' AND merchant_id IS NULL;
    IF NOT FOUND THEN
        -- Same orphan guards as verified IAM-RBAC-04 deployment seed.
        IF EXISTS (SELECT 1 FROM authorization_schema.business_roles WHERE upper(code)='GROUP_OWNER' OR role_id=baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment WHERE role_id=baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.role_permissions WHERE role_id=baseline_role_id)
           OR EXISTS (SELECT 1 FROM membership_schema.member_working_context WHERE role_id=baseline_role_id)
           OR EXISTS (SELECT 1 FROM membership_schema.membership_roles_assignment WHERE role_id=baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.membership_roles WHERE role_id=baseline_role_id)
           OR EXISTS (SELECT 1 FROM authorization_schema.merchant_roles_assignment WHERE role_id=baseline_role_id)
        THEN
            RAISE EXCEPTION 'WP03 GROUP_OWNER identity already reserved or referenced';
        END IF;
        INSERT INTO authorization_schema.business_roles
            (role_id,code,name,description,role_scope,owner_scope,initial_role,
             status,is_system_role,system_assignable,version,created_at,updated_at)
        VALUES (baseline_role_id,'GROUP_OWNER','Chủ Group','Vai trò khởi tạo chủ Group',
                'GROUP','SYSTEM',true,'ACTIVE',false,false,0,now(),now())
        RETURNING * INTO owner_role;
    END IF;
    IF owner_role.role_scope IS DISTINCT FROM 'GROUP'
       OR owner_role.owner_scope IS DISTINCT FROM 'SYSTEM'
       OR owner_role.status IS DISTINCT FROM 'ACTIVE'
       OR owner_role.initial_role IS DISTINCT FROM true
       OR owner_role.owner_id IS NOT NULL OR owner_role.merchant_id IS NOT NULL
       OR owner_role.system_assignable IS DISTINCT FROM false
       OR owner_role.is_system_role IS DISTINCT FROM false
    THEN
        RAISE EXCEPTION 'WP03 existing GROUP_OWNER violates bootstrap contract';
    END IF;

    INSERT INTO authorization_schema.role_permissions_assignment
        (role_permission_id,role_id,permission_id,active,created_at,created_by)
    SELECT gen_random_uuid()::text,owner_role.role_id,p.permission_id,true,now(),'WP03-RBAC-FINAL'
    FROM wp03_owner_baseline b
    JOIN authorization_schema.permissions p ON p.code=b.code
    ON CONFLICT (role_id,permission_id) DO NOTHING;

    -- The Group setup invariant is mandatory. A previously revoked link
    -- must be reviewed explicitly, never automatically reactivated.
    IF (SELECT count(*) FROM authorization_schema.role_permissions_assignment l
        JOIN authorization_schema.permissions p ON p.permission_id=l.permission_id
        WHERE l.role_id=owner_role.role_id AND l.active
          AND p.code IN ('GROUP_DIRECTORY','GROUP_MANAGEMENT')
          AND p.permission_scope='GROUP' AND p.status='ACTIVE') <> 2
    THEN
        RAISE EXCEPTION 'WP03 GROUP_OWNER bootstrap requires two active Group grants';
    END IF;
END $$;

-- Owner operational slice, not preset or staff grants. Each row is explicit
-- and uses current V5_83/V5_84/V5_85/V5_98/V5_102/V5_111 scope and classification.
-- Existing, classified permissions only; do not create planned codes,
-- infer aliases, alter metadata, or reactivate revoked links.
CREATE TEMP TABLE wp03_owner_operational (
    code varchar(255) PRIMARY KEY, permission_scope varchar(20) NOT NULL,
    grant_classification varchar(20) NOT NULL
) ON COMMIT DROP;

INSERT INTO wp03_owner_operational VALUES
 ('CATEGORY_READ','MERCHANT','REDELEGABLE'),
 ('CATEGORY_CREATE','MERCHANT','REDELEGABLE'),
 ('CATEGORY_UPDATE','MERCHANT','REDELEGABLE'),
 ('CATEGORY_DELETE','MERCHANT','PROTECTED'),
 ('CATEGORY_ADOPTION','MERCHANT','REDELEGABLE'),
 ('PRODUCT_READ','MERCHANT','REDELEGABLE'),
 ('PRODUCT_CREATE','MERCHANT','REDELEGABLE'),
 ('PRODUCT_UPDATE','MERCHANT','REDELEGABLE'),
 ('PRODUCT_DELETE','MERCHANT','PROTECTED'),
 ('PRODUCT_ADOPTION','MERCHANT','REDELEGABLE'),
 ('PRODUCT_TEMPLATE_READ','MERCHANT','PROTECTED'),
 ('PRODUCT_TEMPLATE_CREATE','MERCHANT','PROTECTED'),
 ('PRODUCT_TEMPLATE_UPDATE','MERCHANT','PROTECTED'),
 ('PRODUCT_TEMPLATE_DELETE','MERCHANT','PROTECTED'),
 ('PRICING_READ','MERCHANT','REDELEGABLE'),
 ('PRICING_CREATE','MERCHANT','REDELEGABLE'),
 ('PRICING_UPDATE','MERCHANT','REDELEGABLE'),
 ('PRICING_MERCHANT_UPDATE','MERCHANT','REDELEGABLE'),
 ('PRICING_STORE_UPDATE','STORE','REDELEGABLE'),
 ('PRICE_SCHEDULING','MERCHANT','REDELEGABLE'),
 ('BULK_PRICE_MANAGEMENT','MERCHANT','REDELEGABLE'),
 ('PROMOTION_READ','MERCHANT','REDELEGABLE'),
 ('PROMOTION_CREATE','MERCHANT','REDELEGABLE'),
 ('PROMOTION_UPDATE','MERCHANT','REDELEGABLE'),
 ('PROMOTION_DELETE','MERCHANT','PROTECTED'),
 ('CUSTOMER_DIRECTORY','MERCHANT','REDELEGABLE'),
 ('CUSTOMER_OPERATION','MERCHANT','REDELEGABLE'),
 ('SUPPLIER_DIRECTORY','MERCHANT','REDELEGABLE'),
 ('SUPPLIER_OPERATION','MERCHANT','REDELEGABLE'),
 ('INVENTORY_READ','STORE','REDELEGABLE'),
 ('INVENTORY_RECEIVE','STORE','REDELEGABLE'),
 ('INVENTORY_TRANSFER','STORE','REDELEGABLE'),
 ('INVENTORY_ADJUST','STORE','PROTECTED'),
 ('INVENTORY_COST_VIEW','STORE','PROTECTED'),
 ('INVENTORY_LOT_MANAGEMENT','STORE','REDELEGABLE'),
 ('INVENTORY_MOVEMENT_HISTORY','STORE','REDELEGABLE'),
 ('STOCKTAKE_MANAGEMENT','STORE','REDELEGABLE'),
 ('STOCK_ISSUE_MANAGEMENT','STORE','REDELEGABLE'),
 ('MEMBERSHIP_INVITATION','MERCHANT','REDELEGABLE'),
 ('STAFF_READ','MERCHANT','REDELEGABLE'),
 ('ROLE_AUDIT_READ','MERCHANT','PROTECTED'),
 ('BUSINESS_REPORT_READ','MERCHANT','REDELEGABLE'),
 ('FINANCE_VIEW','MERCHANT','REDELEGABLE'),
 ('FINANCE_STORE_VIEW','STORE','REDELEGABLE'),
 ('PAYMENT_OPERATION','MERCHANT','REDELEGABLE'),
 ('ACCOUNTING_REPORT','MERCHANT','REDELEGABLE'),
 ('ACCOUNTING_LEDGER_MANAGEMENT','MERCHANT','REDELEGABLE');

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id,role_id,permission_id,active,created_at,created_by)
SELECT gen_random_uuid()::text,r.role_id,p.permission_id,true,now(),'WP03-RBAC-FINAL'
FROM wp03_owner_operational a
JOIN authorization_schema.permissions p ON p.code=a.code
    AND p.permission_scope=a.permission_scope
    AND p.grant_classification=a.grant_classification
    AND p.status='ACTIVE'
JOIN authorization_schema.business_roles r ON r.code='GROUP_OWNER'
    AND r.merchant_id IS NULL AND r.owner_scope='SYSTEM' AND r.owner_id IS NULL
    AND r.role_scope='GROUP' AND r.initial_role AND r.status='ACTIVE'
ON CONFLICT (role_id,permission_id) DO NOTHING;

DO $$
DECLARE unresolved text;
BEGIN
    SELECT string_agg(a.code, ', ' ORDER BY a.code) INTO unresolved
    FROM wp03_owner_operational a
    WHERE NOT EXISTS (
        SELECT 1 FROM authorization_schema.permissions p
        JOIN authorization_schema.role_permissions_assignment l ON l.permission_id=p.permission_id AND l.active
        JOIN authorization_schema.business_roles r ON r.role_id=l.role_id
        WHERE p.code=a.code AND p.permission_scope=a.permission_scope
          AND p.grant_classification=a.grant_classification AND p.status='ACTIVE'
          AND r.code='GROUP_OWNER' AND r.merchant_id IS NULL
    );
    IF unresolved IS NOT NULL THEN
        RAISE NOTICE 'WP03 remaining catalogue/assignment conflicts (not auto-granted): %', unresolved;
    END IF;
END $$;
