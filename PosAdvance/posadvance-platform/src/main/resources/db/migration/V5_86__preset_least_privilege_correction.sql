-- V5_86: Sửa preset Role mẫu theo nguyên tắc đặc quyền tối thiểu (REVIEW-09).
-- V5_85 gán quyền cho preset chỉ theo grant_classification='REDELEGABLE' mà chưa
--   kiểm tra tương thích permission_scope với role_scope của preset. Hệ quả: preset
--   STORE (thu ngân/kho/quản lý cửa hàng) có thể chứa quyền scope MERCHANT
--   (vd CUSTOMER_DIRECTORY/OPERATION, SUPPLIER_DIRECTORY theo V5_84) — vượt phạm vi
--   cửa hàng, trái least privilege và có thể bị grant policy từ chối khi copyRole.
-- Migration này chỉ XÓA assignment của preset hệ thống, không đụng Role của Merchant
--   đã copy (owner_scope khác SYSTEM / initial_role=false) và không xóa permission.
-- Mọi DELETE đều guard: initial_role = true AND owner_scope = 'SYSTEM'
--   AND code LIKE 'PRESET_%' để tránh va chạm với Role nghiệp vụ trùng tên.
-- Idempotent: chạy lại không còn dòng khớp thì không xóa thêm.

-- 1) Preset STORE chỉ giữ quyền scope STORE.
--    Quyền scope MERCHANT/GROUP/SYSTEM hoặc chưa phân loại (NULL) bị loại khỏi
--    preset STORE; nhu cầu tra cứu khách hàng tại POS phải qua quyền scope STORE
--    riêng (scoped operational access), không dùng quyền Merchant rộng.
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code LIKE 'PRESET_%'
  AND r.role_scope = 'STORE'
  AND (p.permission_scope IS NULL OR p.permission_scope <> 'STORE');

-- 2) Preset MERCHANT chỉ giữ quyền scope MERCHANT hoặc STORE (tập eligible của
--    Role MERCHANT theo RbacPolicy); loại GROUP/SYSTEM/chưa phân loại.
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code LIKE 'PRESET_%'
  AND r.role_scope = 'MERCHANT'
  AND (p.permission_scope IS NULL OR p.permission_scope NOT IN ('MERCHANT', 'STORE'));

-- 3) INVENTORY_TRANSFER không thuộc preset nhân viên kho: chuyển kho cần thẩm quyền
--    cả kho nguồn và kho đích, không tự cấp theo vai trò kho thông thường.
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code LIKE 'PRESET_%'
  AND r.code = 'PRESET_STOCK_STAFF'
  AND p.code = 'INVENTORY_TRANSFER';

-- 4) Preset quản lý cửa hàng không tự gồm xác nhận thanh toán rộng
--    (ORDER_PAYMENT_CONFIRM — chỉ giữ ORDER_PAYMENT_CONFIRM_OWN) và quỹ ca
--    (CASH_SHIFT_FUND — cấp tiền ca là hành động nhạy cảm, Owner cấp tường minh).
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code LIKE 'PRESET_%'
  AND r.code = 'PRESET_STORE_MANAGER'
  AND p.code IN ('ORDER_PAYMENT_CONFIRM', 'CASH_SHIFT_FUND');
