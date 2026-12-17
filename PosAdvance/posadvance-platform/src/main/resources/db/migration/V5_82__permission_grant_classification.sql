-- REVIEW-04 / DEC-AUTH-02,07: phân loại cấp quyền tường minh.
-- Cột delegable (V5_77, NOT NULL DEFAULT false) không phân biệt được
-- "protected, Owner cấp được" với "chưa phân loại/không ai cấp được".
-- grant_classification tách rõ: REDELEGABLE (quản lý Role cấp được),
-- PROTECTED (chỉ Owner đã xác minh cấp), SERVICE_ONLY / SYSTEM_ONLY
-- (không cấp cho Role nghiệp vụ). NULL = chưa phân loại (unknown),
-- fail-closed cho grant mới; assignment hiện hữu được bảo toàn ở tầng
-- service khi cập nhật Role không đổi tập quyền.
-- Chỉ backfill những gì đã có bằng chứng duyệt: 8 mã delegable=true của
-- V5_77 -> REDELEGABLE; ACCOUNTING_POSTING_RETRY (V5_81, DEC-AUTH-11)
-- -> PROTECTED. Phần còn lại giữ NULL chờ phân loại theo consumer
-- evidence, KHÔNG suy diễn từ scope hay delegable=false.
ALTER TABLE authorization_schema.permissions
    ADD COLUMN IF NOT EXISTS grant_classification varchar(20);

ALTER TABLE authorization_schema.permissions
    DROP CONSTRAINT IF EXISTS ck_permissions_grant_classification;
ALTER TABLE authorization_schema.permissions
    ADD CONSTRAINT ck_permissions_grant_classification
    CHECK (grant_classification IS NULL OR grant_classification IN
        ('REDELEGABLE', 'PROTECTED', 'SERVICE_ONLY', 'SYSTEM_ONLY'));

UPDATE authorization_schema.permissions
SET grant_classification = 'REDELEGABLE'
WHERE delegable = true
  AND code IN (
    'PRODUCT_MANAGEMENT',
    'CATEGORY_MANAGEMENT',
    'CUSTOMER_DIRECTORY',
    'CUSTOMER_OPERATION',
    'SUPPLIER_DIRECTORY',
    'SUPPLIER_OPERATION',
    'LOYALTY_DIRECTORY',
    'LOYALTY_OPERATION'
  );

UPDATE authorization_schema.permissions
SET grant_classification = 'PROTECTED'
WHERE code = 'ACCOUNTING_POSTING_RETRY';
