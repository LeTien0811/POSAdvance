-- DEC-AUTH-11: quyền thử lại nghĩa vụ ghi sổ, tách khỏi ACCOUNTING_REPORT
-- (đọc báo cáo không phải quyền mutation). Merchant-scoped, grantable cho
-- Role kế toán/quản lý được ủy quyền, KHÔNG redelegable mặc định
-- (delegable=false theo V5_77). Idempotent.
INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, description, service_code, status, created_at, updated_at)
VALUES
 ('contract-accounting_posting_retry', 'ACCOUNTING_POSTING_RETRY', 'ACCOUNTING', 'POSTING_RETRY',
  'Thử lại nghĩa vụ ghi sổ kế toán', 'POSADVANCE', 'ACTIVE', NOW(), NOW())
ON CONFLICT (permission_id) DO NOTHING;

UPDATE authorization_schema.permissions
SET permission_scope = 'MERCHANT', delegable = false
WHERE code = 'ACCOUNTING_POSTING_RETRY';
