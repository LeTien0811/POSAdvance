-- V5_85: ORDER_PAYMENT_CONFIRM_OWN + preset Role mẫu (REVIEW-08, DEC-AUTH-06/07).
-- Evidence consumer: OrderServiceImpl authorize/checkPermission + OwnOrderReadService
--   + ViewActionCatalogue POS view (CANONICAL_CATALOG_CONSUMER_EVIDENCE.csv, ADD).
--   Ngữ nghĩa đơn của mình, tách khỏi ORDER_PAYMENT_CONFIRM rộng; scope STORE
--   (orders.store_id, POS tại cửa hàng như ORDER_PAYMENT_CONFIRM ở V5_84), REDELEGABLE.
-- Preset dùng cơ chế hiện hữu: business_roles.initial_role=true, owner_scope='SYSTEM',
--   owner_id NULL (đúng predicate BusinessRoleRepository/PermissionRepository),
--   gán quyền qua role_permissions_assignment; copyRole để Merchant nhân bản chỉnh sửa.
-- Chỉ gán mã grant_classification='REDELEGABLE' (guard trong INSERT...SELECT),
--   KHÔNG tự cấp PROTECTED/SYSTEM_ONLY/SERVICE_ONLY qua preset.
-- Idempotent: ON CONFLICT theo partial unique uq_system_role_code (V5_13:
--   (code) WHERE merchant_id IS NULL; preset không khai merchant_id nên NULL)
--   / (role_id, permission_id). Bare ON CONFLICT (code) không suy ra được
--   arbiter từ partial index và unique (merchant_id, code) còn lại.

INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, description, service_code, status, created_at, updated_at)
VALUES
 ('contract-order_payment_confirm_own', 'ORDER_PAYMENT_CONFIRM_OWN', 'ORDER', 'PAYMENT_CONFIRM_OWN',
  'Xác nhận thanh toán đơn của mình', 'POSADVANCE', 'ACTIVE', NOW(), NOW())
ON CONFLICT (permission_id) DO NOTHING;

UPDATE authorization_schema.permissions
SET permission_scope = 'STORE', delegable = true, grant_classification = 'REDELEGABLE'
WHERE code = 'ORDER_PAYMENT_CONFIRM_OWN';

-- Preset roles (initial_role, SYSTEM-owned template)
INSERT INTO authorization_schema.business_roles
 (role_id, code, name, description, role_scope, owner_scope, owner_id, initial_role, status, version, created_at, updated_at)
VALUES
 (gen_random_uuid()::text, 'PRESET_CASHIER', 'Nhân viên thu ngân', 'Preset mẫu: bán hàng và xác nhận thanh toán đơn của mình tại cửa hàng', 'STORE', 'SYSTEM', NULL, true, 'ACTIVE', 0, NOW(), NOW()),
 (gen_random_uuid()::text, 'PRESET_STOCK_STAFF', 'Nhân viên kho', 'Preset mẫu: xem/nhập/chuyển tồn kho cửa hàng', 'STORE', 'SYSTEM', NULL, true, 'ACTIVE', 0, NOW(), NOW()),
 (gen_random_uuid()::text, 'PRESET_STORE_MANAGER', 'Quản lý cửa hàng', 'Preset mẫu: vận hành cửa hàng, không gồm quyền protected', 'STORE', 'SYSTEM', NULL, true, 'ACTIVE', 0, NOW(), NOW()),
 (gen_random_uuid()::text, 'PRESET_ACCOUNTING', 'Kế toán', 'Preset mẫu: xem tài chính/thuế, không gồm phê duyệt hay retry ghi sổ', 'MERCHANT', 'SYSTEM', NULL, true, 'ACTIVE', 0, NOW(), NOW()),
 (gen_random_uuid()::text, 'PRESET_MERCHANT_MANAGER', 'Quản lý doanh nghiệp', 'Preset mẫu: quản trị vận hành Merchant, không gồm quyền protected', 'MERCHANT', 'SYSTEM', NULL, true, 'ACTIVE', 0, NOW(), NOW())
ON CONFLICT (code) WHERE merchant_id IS NULL DO NOTHING;

-- Gán quyền preset: chỉ REDELEGABLE, theo code
INSERT INTO authorization_schema.role_permissions_assignment
 (role_permission_id, role_id, permission_id, created_at, active)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, NOW(), true
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p
  ON p.grant_classification = 'REDELEGABLE' AND p.status = 'ACTIVE'
WHERE r.merchant_id IS NULL AND ((r.code = 'PRESET_CASHIER' AND p.code IN
        ('ORDER_CREATE','ORDER_READ','ORDER_UPDATE','ORDER_PAYMENT_CONFIRM_OWN','CUSTOMER_DIRECTORY','CUSTOMER_OPERATION','PRODUCT_READ','CATEGORY_READ'))
   OR (r.code = 'PRESET_STOCK_STAFF' AND p.code IN
        ('INVENTORY_READ','INVENTORY_RECEIVE','INVENTORY_TRANSFER','PRODUCT_READ','STORE_PRODUCT_READ','SUPPLIER_DIRECTORY'))
   OR (r.code = 'PRESET_STORE_MANAGER' AND p.code IN
        ('ORDER_CREATE','ORDER_READ','ORDER_UPDATE','ORDER_PAYMENT_CONFIRM','ORDER_PAYMENT_CONFIRM_OWN',
         'INVENTORY_READ','INVENTORY_RECEIVE','INVENTORY_TRANSFER','CASH_SHIFT_FUND',
         'CUSTOMER_DIRECTORY','CUSTOMER_OPERATION','PRODUCT_READ','STORE_READ','STORE_UPDATE',
         'STORE_PRODUCT_READ','STORE_PRODUCT_CREATE','STORE_PRODUCT_UPDATE','FINANCE_STORE_VIEW','PRICING_STORE_UPDATE','STAFF_READ'))
   OR (r.code = 'PRESET_ACCOUNTING' AND p.code IN
        ('FINANCE_VIEW','FINANCE_EXPORT','FINANCE_BANK_VIEW','TAX_READ','TAX_REPORT','BUSINESS_REPORT_READ','CATALOG_READ'))
   OR (r.code = 'PRESET_MERCHANT_MANAGER' AND p.code IN
        ('PRODUCT_CREATE','PRODUCT_READ','PRODUCT_UPDATE','CATEGORY_CREATE','CATEGORY_READ','CATEGORY_UPDATE',
         'PRICING_CREATE','PRICING_READ','PRICING_UPDATE','PROMOTION_CREATE','PROMOTION_READ','PROMOTION_UPDATE',
         'CUSTOMER_DIRECTORY','CUSTOMER_OPERATION','SUPPLIER_DIRECTORY','SUPPLIER_OPERATION',
         'LOYALTY_DIRECTORY','LOYALTY_OPERATION','FINANCE_VIEW','BUSINESS_REPORT_READ','STAFF_READ','CATALOG_READ')))
ON CONFLICT (role_id, permission_id) DO NOTHING;
