-- GRADUATION-FINAL-01 / WP-02 residual ADD: seed subset an toàn có bằng chứng
-- endpoint-enforcement từng mã (consumer evidence ADD, chưa seed).
-- Tiêu chí subset: (1) @RequirePermission thật trên controller candidate,
-- (2) scope MERCHANT tường minh trong consumer evidence (không suy diễn
-- BUSINESS -> MERCHANT theo REVIEW-02), (3) không nhạy cảm,
-- delegable_proposed=Y -> REDELEGABLE, delegable=true nhất quán V5_82/V5_85,
-- (4) chưa được seed bởi migration trước (ACCOUNTING_RECONCILIATION V5_88,
-- ORDER_PAYMENT_CONFIRM_OWN V5_85 không lặp lại ở đây).
-- Không tự gán vào preset/role nào; Owner/quản lý Role cấp tường minh.
-- Idempotent: ON CONFLICT (code) DO NOTHING; UPDATE chỉ điền cột còn NULL,
-- không ghi đè scope/classification non-null đã có.
--
-- Bằng chứng từng mã:
-- - ACCOUNTING_LEDGER_MANAGEMENT: PostingAccountMappingController
--   @RequirePermission(ACCOUNTING_LEDGER_MANAGEMENT, "ACCOUNTING") x3
--   (list/create/approve mapping), merchant từ WorkingContext.
-- - ACCOUNTING_REPORT: AccountingReadController
--   @RequirePermission(ACCOUNTING_REPORT, "ACCOUNTING") x3 (journal read).
--   Chỉ đọc/báo cáo, không phải mutation authority (DEC-AUTH-11).
-- - BULK_PRICE_MANAGEMENT: PricingBulkOperationController
--   @RequirePermission(BULK_PRICE_MANAGEMENT, "PRICE") x2.
-- - CATEGORY_ADOPTION: CategoryController
--   @RequirePermission("CATEGORY_ADOPTION,CATEGORY_MANAGEMENT", "CATEGORY") x3
--   (comma = ANY; mã đứng riêng được cấp độc lập với CATEGORY_MANAGEMENT).
-- - MEMBERSHIP_INVITATION: StaffInvitationController
--   @RequirePermission("MEMBERSHIP_INVITATION", "MEMBERSHIP") nhiều endpoint.
-- - PRICE_SCHEDULING: ScheduledPricingController + PricingManagementController
--   + PriceHistoryController @RequirePermission(PRICE_SCHEDULING, "PRICE").
-- - PRODUCT_ADOPTION: ProductTemplateController
--   @RequirePermission("PRODUCT_ADOPTION,PRODUCT_MANAGEMENT", "PRODUCT")
--   cho adopt; list anyOf thêm PRODUCT_CATALOG.

INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, description, service_code, status,
  permission_scope, delegable, grant_classification, created_at, updated_at)
VALUES
 ('contract-accounting_ledger_management', 'ACCOUNTING_LEDGER_MANAGEMENT',
  'ACCOUNTING', 'LEDGER_MANAGEMENT', 'Quản lý sổ kế toán và ánh xạ tài khoản ghi sổ',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-accounting_report', 'ACCOUNTING_REPORT',
  'ACCOUNTING', 'REPORT', 'Xem báo cáo kế toán',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-bulk_price_management', 'BULK_PRICE_MANAGEMENT',
  'PRICE', 'BULK_MANAGEMENT', 'Quản lý giá hàng loạt',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-category_adoption', 'CATEGORY_ADOPTION',
  'CATEGORY', 'ADOPTION', 'Nhận mẫu danh mục vào Merchant',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-membership_invitation', 'MEMBERSHIP_INVITATION',
  'MEMBERSHIP', 'INVITATION', 'Mời thành viên vào Merchant',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-price_scheduling', 'PRICE_SCHEDULING',
  'PRICE', 'SCHEDULING', 'Lên lịch giá theo thời gian hiệu lực',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW()),
 ('contract-product_adoption', 'PRODUCT_ADOPTION',
  'PRODUCT', 'ADOPTION', 'Nhận mẫu sản phẩm vào Merchant',
  'POSADVANCE', 'ACTIVE', 'MERCHANT', true, 'REDELEGABLE', NOW(), NOW())
ON CONFLICT (code) DO NOTHING;

-- Chỉ điền khi còn NULL (mã có thể đã tồn tại từ seed khác chưa phân loại);
-- conflicting non-null giữ nguyên để UAT/validation phát hiện, không ghi đè.
UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope, 'MERCHANT'),
    grant_classification = COALESCE(grant_classification, 'REDELEGABLE'),
    delegable = CASE WHEN grant_classification IS NULL THEN true ELSE delegable END
WHERE code IN (
    'ACCOUNTING_LEDGER_MANAGEMENT',
    'ACCOUNTING_REPORT',
    'BULK_PRICE_MANAGEMENT',
    'CATEGORY_ADOPTION',
    'MEMBERSHIP_INVITATION',
    'PRICE_SCHEDULING',
    'PRODUCT_ADOPTION'
);
