-- V5_87: Siết chặt danh tính preset Role mẫu (REVIEW-10).
-- V5_86 dùng mẫu tiền tố PRESET_ — mẫu này có thể khớp Role hệ thống khác
--   trong tương lai và không khẳng định đúng 5 preset của V5_85. Migration này
--   thay bằng danh sách tường minh đúng 5 mã preset, không dùng mẫu tiền tố.
-- Đồng thời loại INVENTORY_TRANSFER khỏi PRESET_STORE_MANAGER: chuyển kho cần
--   thẩm quyền cả kho nguồn và kho đích (REVIEW-08/09), không tự cấp theo
--   preset quản lý cửa hàng; Owner cấp tường minh khi cần.
-- Chỉ XÓA assignment của preset hệ thống; không đụng Role Merchant đã copy
--   (initial_role=false / owner_scope khác SYSTEM), không xóa permission.
-- Idempotent: chạy lại không còn dòng khớp thì không xóa thêm.

-- 0) Khẳng định danh tính preset: mọi Role mang một trong 5 mã preset phải là
--    initial_role của SYSTEM. Nếu tồn tại Role trùng mã nhưng khác danh tính
--    (va chạm code với Role nghiệp vụ), dừng migration để đối soát thủ công
--    thay vì âm thầm sửa nhầm Role.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM authorization_schema.business_roles r
        WHERE r.code IN ('PRESET_CASHIER', 'PRESET_STOCK_STAFF', 'PRESET_STORE_MANAGER',
                         'PRESET_ACCOUNTING', 'PRESET_MERCHANT_MANAGER')
          AND (r.initial_role IS DISTINCT FROM true OR r.owner_scope IS DISTINCT FROM 'SYSTEM')
    ) THEN
        RAISE EXCEPTION 'V5_87: preset code collision - role with preset code is not SYSTEM initial_role';
    END IF;
END $$;

-- 1) Preset STORE chỉ giữ quyền scope STORE (lặp lại V5_86 với danh sách mã
--    tường minh thay cho mẫu tiền tố).
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code IN ('PRESET_CASHIER', 'PRESET_STOCK_STAFF', 'PRESET_STORE_MANAGER',
                 'PRESET_ACCOUNTING', 'PRESET_MERCHANT_MANAGER')
  AND r.role_scope = 'STORE'
  AND (p.permission_scope IS NULL OR p.permission_scope <> 'STORE');

-- 2) Preset MERCHANT chỉ giữ quyền scope MERCHANT hoặc STORE.
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code IN ('PRESET_CASHIER', 'PRESET_STOCK_STAFF', 'PRESET_STORE_MANAGER',
                 'PRESET_ACCOUNTING', 'PRESET_MERCHANT_MANAGER')
  AND r.role_scope = 'MERCHANT'
  AND (p.permission_scope IS NULL OR p.permission_scope NOT IN ('MERCHANT', 'STORE'));

-- 3) INVENTORY_TRANSFER không thuộc preset nhân viên kho lẫn quản lý cửa hàng:
--    chuyển kho cần thẩm quyền cả hai đầu, cấp tường minh theo quy trình.
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code IN ('PRESET_CASHIER', 'PRESET_STOCK_STAFF', 'PRESET_STORE_MANAGER',
                 'PRESET_ACCOUNTING', 'PRESET_MERCHANT_MANAGER')
  AND r.code IN ('PRESET_STOCK_STAFF', 'PRESET_STORE_MANAGER')
  AND p.code = 'INVENTORY_TRANSFER';

-- 4) Preset quản lý cửa hàng không tự gồm xác nhận thanh toán rộng và quỹ ca
--    (giữ nguyên từ V5_86, danh sách mã tường minh).
DELETE FROM authorization_schema.role_permissions_assignment a
USING authorization_schema.business_roles r,
      authorization_schema.permissions p
WHERE a.role_id = r.role_id
  AND a.permission_id = p.permission_id
  AND r.initial_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code IN ('PRESET_CASHIER', 'PRESET_STOCK_STAFF', 'PRESET_STORE_MANAGER',
                 'PRESET_ACCOUNTING', 'PRESET_MERCHANT_MANAGER')
  AND r.code = 'PRESET_STORE_MANAGER'
  AND p.code IN ('ORDER_PAYMENT_CONFIRM', 'CASH_SHIFT_FUND');
