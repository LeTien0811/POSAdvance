-- WP-03: explicit Store read scope. Preserve legacy ORDER_READ and copied roles.
INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, description, service_code, status, created_at, updated_at, permission_scope, delegable, grant_classification)
VALUES
 ('contract-order_read_own', 'ORDER_READ_OWN', 'ORDER', 'READ_OWN', 'Đọc đơn hàng do mình tạo', 'POSADVANCE', 'ACTIVE', NOW(), NOW(), 'STORE', true, 'REDELEGABLE'),
 ('contract-order_read_store', 'ORDER_READ_STORE', 'ORDER', 'READ_STORE', 'Đọc tất cả đơn hàng tại cửa hàng được cấp quyền', 'POSADVANCE', 'ACTIVE', NOW(), NOW(), 'STORE', true, 'REDELEGABLE')
ON CONFLICT (permission_id) DO NOTHING;

-- Only system-owned initial presets; never upgrade copied/custom roles implicitly.
INSERT INTO authorization_schema.role_permissions_assignment
 (role_permission_id, role_id, permission_id, created_at, active)
SELECT gen_random_uuid()::text, r.role_id, p.permission_id, NOW(), true
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p ON p.status = 'ACTIVE' AND p.grant_classification = 'REDELEGABLE'
WHERE r.initial_role = true AND r.owner_scope = 'SYSTEM' AND r.owner_id IS NULL AND r.merchant_id IS NULL
  AND ((r.code = 'PRESET_CASHIER' AND p.code = 'ORDER_READ_OWN')
    OR (r.code = 'PRESET_STORE_MANAGER' AND p.code = 'ORDER_READ_STORE'))
ON CONFLICT (role_id, permission_id) DO NOTHING;
