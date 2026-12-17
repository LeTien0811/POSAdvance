-- GRADUATION-FINAL-01 residual catalog: subset có endpoint-enforcement thật.
-- PLANNED thuần (KPI/POLICY_*/TAX_* constant-only) không seed: chưa consumer,
-- seed sẽ là fake readiness. Nhóm dưới đây ADD residual, delegable=Y,
-- không nhạy cảm, scope xác định từng mã (REVIEW-02, không mặc định BUSINESS):
-- - INVENTORY_LOT_MANAGEMENT: StockLotController @RequirePermission x9,
--   lô thuộc Store -> STORE.
-- - INVENTORY_MOVEMENT_HISTORY: InventoryMovementController, lịch sử theo
--   Store -> STORE, chỉ đọc.
-- - STOCKTAKE_MANAGEMENT: StockTakeController, kiểm kê tại Store -> STORE.
-- - STOCK_ISSUE_MANAGEMENT: StockIssueController, xuất kho tại Store -> STORE.
-- - PAYMENT_OPERATION: CustomerDebtController POST entries, merchant từ
--   WorkingContext -> MERCHANT.
-- REDELEGABLE/delegable=true nhất quán V5_98; không gán preset/role.
-- Idempotent ON CONFLICT DO NOTHING; UPDATE chỉ điền NULL.

INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, description, service_code, status,
  permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('contract-inventory_lot_management', 'INVENTORY_LOT_MANAGEMENT',
  'LOT', 'MANAGEMENT', 'Quản lý lô hàng và ưu tiên xuất lô tại cửa hàng',
  'POSADVANCE', 'ACTIVE', 'STORE', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-inventory_movement_history', 'INVENTORY_MOVEMENT_HISTORY',
  'INVENTORY', 'MOVEMENT_HISTORY', 'Xem lịch sử biến động tồn kho cửa hàng',
  'POSADVANCE', 'ACTIVE', 'STORE', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-stocktake_management', 'STOCKTAKE_MANAGEMENT',
  'INVENTORY', 'STOCKTAKE_MANAGEMENT', 'Quản lý kiểm kê tại cửa hàng',
  'POSADVANCE', 'ACTIVE', 'STORE', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-stock_issue_management', 'STOCK_ISSUE_MANAGEMENT',
  'INVENTORY', 'STOCK_ISSUE_MANAGEMENT', 'Quản lý xuất kho tại cửa hàng',
  'POSADVANCE', 'ACTIVE', 'STORE', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-payment_operation', 'PAYMENT_OPERATION',
  'FINANCE', 'OPERATION', 'Thao tác thanh toán và ghi/trả nợ khách hàng',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW())
ON CONFLICT (code) DO NOTHING;

UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope,
        CASE WHEN code = 'PAYMENT_OPERATION' THEN 'MERCHANT' ELSE 'STORE' END),
    grant_classification = COALESCE(grant_classification, 'REDELEGABLE'),
    delegable = CASE WHEN grant_classification IS NULL THEN true ELSE delegable END
WHERE code IN (
    'INVENTORY_LOT_MANAGEMENT',
    'INVENTORY_MOVEMENT_HISTORY',
    'STOCKTAKE_MANAGEMENT',
    'STOCK_ISSUE_MANAGEMENT',
    'PAYMENT_OPERATION'
);
