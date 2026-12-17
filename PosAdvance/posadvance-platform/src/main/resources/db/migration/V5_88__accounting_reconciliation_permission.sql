-- DEC-AUTH-11: quyền đọc đối soát kế toán, tách khỏi ACCOUNTING_REPORT
-- (báo cáo) và ACCOUNTING_POSTING_RETRY (mutation thử lại, PROTECTED V5_82).
-- Consumer đã xác minh: PostingObligationController GET list/detail
-- @RequirePermission(ACCOUNTING_RECONCILIATION, "ACCOUNTING") và
-- ViewActionCatalogue registerBusinessView ACCOUNTING; trước migration này
-- mã chỉ có constant/FE, chưa seed (ADD trong consumer evidence) nên
-- không Role nào cấp được và endpoint luôn fail-closed.
-- Merchant-scoped, REDELEGABLE cho quản lý Role cấp cho kế toán/quản lý,
-- delegable=true nhất quán với grant_classification (V5_82/V5_85 pattern).
-- Không tự gán vào preset nào. Idempotent theo pattern V5_81.
INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, description, service_code, status, created_at, updated_at)
VALUES
 ('contract-accounting_reconciliation', 'ACCOUNTING_RECONCILIATION', 'ACCOUNTING', 'RECONCILIATION',
  'Đối soát kế toán', 'POSADVANCE', 'ACTIVE', NOW(), NOW())
ON CONFLICT (permission_id) DO NOTHING;

UPDATE authorization_schema.permissions
SET permission_scope = 'MERCHANT', delegable = true, grant_classification = 'REDELEGABLE'
WHERE code = 'ACCOUNTING_RECONCILIATION';
