-- WP-02 / DEC-GRAD-04: phân loại delegable tường minh cho permission.
-- permissionScope KHÔNG tương đương delegable: scope cho biết phạm vi áp dụng,
-- delegable cho biết Owner/Manager có được ủy quyền cấp cho Role nghiệp vụ hay không.
-- Mặc định FALSE (fail-closed): permission chưa được phân loại thì không delegable.
-- Chỉ bật TRUE cho các mã nghiệp vụ vận hành rõ ràng dưới đây (quản lý danh mục,
-- khách hàng, nhà cung cấp, loyalty trong phạm vi Merchant/Store).
-- Cố ý GIỮ FALSE chờ Owner duyệt riêng: ROLE_MANAGEMENT, AUTHORIZATION_AUDIT,
-- SYSTEM_AUDIT_READ, GROUP_MANAGEMENT, MERCHANT_MANAGEMENT, STORE_MANAGEMENT,
-- GROUP_DIRECTORY và mọi permission scope SYSTEM / chưa phân loại scope.
ALTER TABLE authorization_schema.permissions
    ADD COLUMN IF NOT EXISTS delegable boolean NOT NULL DEFAULT false;

UPDATE authorization_schema.permissions
SET delegable = true
WHERE code IN (
    'PRODUCT_MANAGEMENT',
    'CATEGORY_MANAGEMENT',
    'CUSTOMER_DIRECTORY',
    'CUSTOMER_OPERATION',
    'SUPPLIER_DIRECTORY',
    'SUPPLIER_OPERATION',
    'LOYALTY_DIRECTORY',
    'LOYALTY_OPERATION'
)
AND permission_scope IN ('BUSINESS', 'MERCHANT', 'STORE');
