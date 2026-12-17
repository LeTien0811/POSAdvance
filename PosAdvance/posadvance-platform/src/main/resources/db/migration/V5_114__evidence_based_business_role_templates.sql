-- WP03 R3: evidence-based initial Business Role templates, not SYSTEM admin roles.
-- No assignment to a user or update of existing presets/copies. Scope and classification
-- are checked before insert; missing/unclassified/protected grants fail closed.
SET LOCAL lock_timeout = '5s';
LOCK TABLE authorization_schema.business_roles, authorization_schema.permissions,
           authorization_schema.role_permissions_assignment IN SHARE ROW EXCLUSIVE MODE;
CREATE TEMP TABLE wp03_r3_presets(code text PRIMARY KEY, name text NOT NULL,
  role_scope text NOT NULL, description text NOT NULL) ON COMMIT DROP;
INSERT INTO wp03_r3_presets VALUES
 ('PRESET_CATALOG_ADOPTION','Nhân viên tiếp nhận danh mục và sản phẩm','MERCHANT','Tra cứu, tạo và tiếp nhận mẫu danh mục/sản phẩm; không sửa trạng thái hay giá.'),
 ('PRESET_PRICE_VIEWER','Nhân viên tra cứu giá và khuyến mãi','MERCHANT','Tra cứu bảng giá, sản phẩm, danh mục và khuyến mãi; không thay đổi giá.'),
 ('PRESET_SUPPLIER_OPERATOR','Nhân viên quản lý nhà cung cấp','MERCHANT','Tra cứu và cập nhật hồ sơ nhà cung cấp; không nhập/xuất kho hoặc duyệt thanh toán.'),
 ('PRESET_CUSTOMER_OPERATOR','Nhân viên quản lý khách hàng','MERCHANT','Tra cứu và ghi nhận hồ sơ khách hàng; không tự cấp quyền thu nợ hoặc hoàn tiền.'),
 ('PRESET_LEDGER_VIEWER','Nhân viên tra cứu sổ kế toán','MERCHANT','Đọc sổ cái và đối soát nghĩa vụ ghi sổ; không thử lại ghi sổ hoặc phê duyệt.'),
 ('PRESET_SALES_CLERK','Nhân viên lập đơn bán hàng','STORE','Lập đơn và đọc đơn của chính mình; không xác nhận thanh toán hoặc đọc toàn cửa hàng.');
CREATE TEMP TABLE wp03_r3_preset_grants(role_code text NOT NULL, permission_code text NOT NULL,
  permission_scope text NOT NULL, PRIMARY KEY(role_code,permission_code)) ON COMMIT DROP;
INSERT INTO wp03_r3_preset_grants VALUES
 ('PRESET_CATALOG_ADOPTION','CATEGORY_READ','MERCHANT'),
 ('PRESET_CATALOG_ADOPTION','CATEGORY_CREATE','MERCHANT'),
 ('PRESET_CATALOG_ADOPTION','CATEGORY_ADOPTION','MERCHANT'),
 ('PRESET_CATALOG_ADOPTION','PRODUCT_READ','MERCHANT'),
 ('PRESET_CATALOG_ADOPTION','PRODUCT_CREATE','MERCHANT'),
 ('PRESET_CATALOG_ADOPTION','PRODUCT_ADOPTION','MERCHANT'),
 ('PRESET_CATALOG_ADOPTION','PRICING_READ','MERCHANT'),
 ('PRESET_PRICE_VIEWER','CATEGORY_READ','MERCHANT'),
 ('PRESET_PRICE_VIEWER','PRODUCT_READ','MERCHANT'),
 ('PRESET_PRICE_VIEWER','PRICING_READ','MERCHANT'),
 ('PRESET_PRICE_VIEWER','PROMOTION_READ','MERCHANT'),
 ('PRESET_SUPPLIER_OPERATOR','SUPPLIER_DIRECTORY','MERCHANT'),
 ('PRESET_SUPPLIER_OPERATOR','SUPPLIER_OPERATION','MERCHANT'),
 ('PRESET_CUSTOMER_OPERATOR','CUSTOMER_DIRECTORY','MERCHANT'),
 ('PRESET_CUSTOMER_OPERATOR','CUSTOMER_OPERATION','MERCHANT'),
 ('PRESET_LEDGER_VIEWER','ACCOUNTING_REPORT','MERCHANT'),
 ('PRESET_LEDGER_VIEWER','ACCOUNTING_RECONCILIATION','MERCHANT'),
 ('PRESET_SALES_CLERK','ORDER_CREATE','STORE'),
 ('PRESET_SALES_CLERK','ORDER_READ_OWN','STORE');

DO $$
DECLARE conflict_codes text;
BEGIN
 SELECT string_agg(g.permission_code, ', ' ORDER BY g.permission_code) INTO conflict_codes
 FROM wp03_r3_preset_grants g
 LEFT JOIN authorization_schema.permissions p ON p.code=g.permission_code
 WHERE p.permission_id IS NULL OR p.status IS DISTINCT FROM 'ACTIVE'
    OR p.permission_scope IS DISTINCT FROM g.permission_scope
    OR p.grant_classification IS DISTINCT FROM 'REDELEGABLE'
    OR p.delegable IS DISTINCT FROM true;
 IF conflict_codes IS NOT NULL THEN
    RAISE EXCEPTION 'R3 preset permission contract conflict: %', conflict_codes;
 END IF;
 IF EXISTS (
   SELECT 1 FROM wp03_r3_presets s JOIN authorization_schema.business_roles r
     ON r.merchant_id IS NULL AND upper(r.code)=s.code
   WHERE r.code IS DISTINCT FROM s.code OR r.role_scope IS DISTINCT FROM s.role_scope
     OR r.owner_scope IS DISTINCT FROM 'SYSTEM' OR r.owner_id IS NOT NULL
     OR r.initial_role IS DISTINCT FROM true OR r.status IS DISTINCT FROM 'ACTIVE'
     OR r.is_system_role IS DISTINCT FROM false OR r.system_assignable IS DISTINCT FROM false
 ) THEN
    RAISE EXCEPTION 'R3 preset role identity conflict';
 END IF;
END $$;

INSERT INTO authorization_schema.business_roles
 (role_id,code,name,description,role_scope,owner_scope,owner_id,initial_role,
  is_system_role,system_assignable,status,version,created_at,updated_at)
SELECT 'wp03-r3-' || lower(code),code,name,description,role_scope,'SYSTEM',NULL,true,
       false,false,'ACTIVE',0,now(),now()
FROM wp03_r3_presets
ON CONFLICT (code) WHERE merchant_id IS NULL DO NOTHING;

INSERT INTO authorization_schema.role_permissions_assignment
 (role_permission_id,role_id,permission_id,active,created_at,created_by)
SELECT gen_random_uuid()::text,r.role_id,p.permission_id,true,now(),'WP03-RBAC-R3'
FROM wp03_r3_preset_grants g
JOIN wp03_r3_presets s ON s.code=g.role_code
JOIN authorization_schema.business_roles r ON r.code=s.code AND r.merchant_id IS NULL
 AND r.role_scope=s.role_scope AND r.owner_scope='SYSTEM' AND r.owner_id IS NULL AND r.initial_role
JOIN authorization_schema.permissions p ON p.code=g.permission_code
 AND p.permission_scope=g.permission_scope AND p.status='ACTIVE'
 AND p.grant_classification='REDELEGABLE' AND p.delegable
ON CONFLICT (role_id,permission_id) DO NOTHING;
-- Do not reactivate previously revoked links. Fail if a new preset is incomplete
-- or contains an unexpected active grant (never silently remove role history).
DO $$
BEGIN
 IF EXISTS (
   SELECT 1 FROM wp03_r3_preset_grants g
   JOIN authorization_schema.business_roles r ON r.code=g.role_code AND r.merchant_id IS NULL
   JOIN authorization_schema.permissions p ON p.code=g.permission_code
   WHERE NOT EXISTS (SELECT 1 FROM authorization_schema.role_permissions_assignment l
       WHERE l.role_id=r.role_id AND l.permission_id=p.permission_id AND l.active)
 ) OR EXISTS (
   SELECT 1 FROM wp03_r3_presets s
   JOIN authorization_schema.business_roles r ON r.code=s.code AND r.merchant_id IS NULL
   JOIN authorization_schema.role_permissions_assignment l ON l.role_id=r.role_id AND l.active
   JOIN authorization_schema.permissions p ON p.permission_id=l.permission_id
   WHERE NOT EXISTS (SELECT 1 FROM wp03_r3_preset_grants g
       WHERE g.role_code=s.code AND g.permission_code=p.code)
 ) THEN
    RAISE EXCEPTION 'R3 preset grants differ from immutable evidence-backed template';
 END IF;
END $$;
