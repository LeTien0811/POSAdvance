-- V5_83: Backfill permission_scope + grant_classification cho mã ĐÃ seed (REVIEW-06, DEC-AUTH-05/06).
-- Chỉ UPDATE, không INSERT mã mới; guard grant_classification IS NULL để không ghi đè phân loại đã duyệt (V5_82).
-- Nguồn: PERMISSION_DELEGABLE_MATRIX.md mục A (153 mã đã seed) + CANONICAL_CATALOG_CONSUMER_EVIDENCE.csv.
-- Phân loại: delegable Y (operational/read-only) -> REDELEGABLE; nhạy cảm N -> PROTECTED;
--   machine system -> SYSTEM_ONLY, worker/execute/publish -> SERVICE_ONLY.
-- Scope: MERCHANT/STORE/SYSTEM theo matrix; BUSINESS chỉ map MERCHANT khi evidence ghi rõ nhân viên Merchant (AI Assistant),
--   còn lại giữ permission_scope NULL (fail-closed, chưa grant được) chờ chốt từng mã: CASH_SHIFT_FLOAT_CONFIGURE, CASH_SHIFT_FUND, CUSTOMER_DIRECTORY, CUSTOMER_OPERATION, INVENTORY_ADJUST, INVENTORY_COST_VIEW, INVENTORY_READ, INVENTORY_RECEIVE, INVENTORY_RECONCILE, INVENTORY_TRANSFER, LOYALTY_DIRECTORY, LOYALTY_OPERATION, ORDER_CANCEL, ORDER_CREATE, ORDER_PAYMENT_CONFIRM, ORDER_READ, ORDER_REFUND, ORDER_UPDATE, PROMOTION_CREATE, PROMOTION_DELETE, PROMOTION_READ, PROMOTION_UPDATE, SALES_REFUND_EXECUTE, SALES_RETURN_INSPECT, SALES_RETURN_REFUND_APPROVE, SALES_RETURN_REQUEST_CREATE, STOCK_DISPOSAL_APPROVE, SUPPLIER_DIRECTORY, SUPPLIER_OPERATION.
-- Loại trừ unresolved FE-only (chưa seed, không thuộc migration này): MERCHANT_DIRECTORY, MERCHANT_MANAGEMENT, STORE_MANAGEMENT;
--   55 mã ADD candidate cũng chưa seed tại đây, cần chứng minh enforcement trước khi INSERT (REVIEW-02).
-- Role template: không có bảng role_template/RoleTemplate trong repo (search 2026-12-16: chỉ audit action ROLE_TEMPLATE_COPIED)
--   nên không seed template tại đây — gap ghi nhận, cần contract bảng template trước.
-- Counts theo (scope, classification): {('MERCHANT', 'PROTECTED'): 28, ('MERCHANT', 'REDELEGABLE'): 39, ('STORE', 'PROTECTED'): 1, ('STORE', 'REDELEGABLE'): 8, ('SYSTEM', 'SERVICE_ONLY'): 6, ('SYSTEM', 'SYSTEM_ONLY'): 42, (None, 'PROTECTED'): 10, (None, 'REDELEGABLE'): 19}; tổng 153 mã, scope NULL 29.

UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope, 'MERCHANT'), grant_classification = 'PROTECTED'
WHERE grant_classification IS NULL
  AND code IN (
        'CATALOG_CREATE',
        'CATALOG_DELETE',
        'CATALOG_UPDATE',
        'CATEGORY_DELETE',
        'FINANCE_BANK_MANAGE',
        'FINANCE_BANK_VIEW_FULL',
        'FINANCE_RECONCILE',
        'PRICING_DELETE',
        'PRICING_SYSTEM_UPDATE',
        'PRODUCT_DELETE',
        'PRODUCT_TEMPLATE_CREATE',
        'PRODUCT_TEMPLATE_DELETE',
        'PRODUCT_TEMPLATE_READ',
        'PRODUCT_TEMPLATE_UPDATE',
        'ROLE_ASSIGN',
        'ROLE_AUDIT_READ',
        'ROLE_CREATE',
        'ROLE_DELEGATE',
        'ROLE_READ',
        'ROLE_STATUS_UPDATE',
        'ROLE_STEWARDSHIP_TRANSFER',
        'ROLE_UPDATE',
        'STAFF_DISCIPLINE_APPROVE',
        'STAFF_MANAGE',
        'STAFF_PROMOTION_APPROVE',
        'STAFF_TRANSFER_APPROVE',
        'TAX_APPROVE',
        'TAX_REVOKE'
  );

UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope, 'MERCHANT'), grant_classification = 'REDELEGABLE'
WHERE grant_classification IS NULL
  AND code IN (
        'BUSINESS_REPORT_READ',
        'CATALOG_READ',
        'CATEGORY_CREATE',
        'CATEGORY_READ',
        'CATEGORY_UPDATE',
        'FINANCE_BANK_VIEW',
        'FINANCE_EXPORT',
        'FINANCE_VIEW',
        'PRICING_CREATE',
        'PRICING_MERCHANT_UPDATE',
        'PRICING_READ',
        'PRICING_UPDATE',
        'PRODUCT_CREATE',
        'PRODUCT_READ',
        'PRODUCT_UPDATE',
        'STAFF_CREATE_REQUEST',
        'STAFF_DISCIPLINE_CREATE',
        'STAFF_PROMOTION_REQUEST',
        'STAFF_READ',
        'STAFF_TRANSFER_REQUEST',
        'TAX_CREATE',
        'TAX_READ',
        'TAX_REPORT',
        'TAX_UPDATE',
        'machine.ai.request.cancel',
        'machine.ai.request.create',
        'machine.ai.request.read',
        'machine.ai.result.read',
        'machine.availability.read',
        'machine.conversation.create',
        'machine.conversation.message.create',
        'machine.conversation.read',
        'machine.conversation.use',
        'machine.document.create',
        'machine.document.download',
        'machine.document.read',
        'machine.document.update',
        'machine.document.use',
        'machine.legal.search'
  );

UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope, 'STORE'), grant_classification = 'PROTECTED'
WHERE grant_classification IS NULL
  AND code IN (
        'STORE_PRODUCT_DELETE'
  );

UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope, 'STORE'), grant_classification = 'REDELEGABLE'
WHERE grant_classification IS NULL
  AND code IN (
        'FINANCE_STORE_VIEW',
        'PRICING_STORE_UPDATE',
        'STORE_PRODUCT_CREATE',
        'STORE_PRODUCT_OVERRIDE',
        'STORE_PRODUCT_READ',
        'STORE_PRODUCT_UPDATE',
        'STORE_READ',
        'STORE_UPDATE'
  );

UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope, 'SYSTEM'), grant_classification = 'SERVICE_ONLY'
WHERE grant_classification IS NULL
  AND code IN (
        'machine.ai.request.execute',
        'machine.ai.result.publish',
        'machine.membership.reconcile',
        'machine.worker.claim',
        'machine.worker.heartbeat',
        'machine.worker.result'
  );

UPDATE authorization_schema.permissions
SET permission_scope = COALESCE(permission_scope, 'SYSTEM'), grant_classification = 'SYSTEM_ONLY'
WHERE grant_classification IS NULL
  AND code IN (
        'machine.ai.outbox.monitor',
        'machine.ai.verification.read',
        'machine.conversation.archive',
        'machine.document.delete',
        'machine.document.purge.read',
        'machine.evaluation.read',
        'machine.evaluation.run',
        'machine.job.cancel',
        'machine.job.execute',
        'machine.job.manage',
        'machine.job.monitor',
        'machine.job.replay.admin',
        'machine.job.retry',
        'machine.knowledge.publish',
        'machine.knowledge.review',
        'machine.legal.approve',
        'machine.legal.create',
        'machine.legal.index.release',
        'machine.legal.relations.manage',
        'machine.legal.retract',
        'machine.legal.update',
        'machine.membership.read',
        'machine.model.activate',
        'machine.model.approve',
        'machine.model.compare',
        'machine.model.evaluate',
        'machine.model.fine_tune',
        'machine.model.import',
        'machine.model.manage',
        'machine.model.quantize',
        'machine.model.read',
        'machine.model.rollback',
        'machine.operations.observe',
        'machine.rule.approve',
        'machine.rule.create',
        'machine.rule.manage',
        'machine.rule.read',
        'machine.rule.update',
        'machine.runtime.gpu.quota.manage',
        'machine.runtime.gpu.read',
        'machine.runtime.maintenance.manage',
        'machine.runtime.read'
  );

UPDATE authorization_schema.permissions
SET grant_classification = 'PROTECTED'
WHERE grant_classification IS NULL
  AND code IN (
        'CASH_SHIFT_FLOAT_CONFIGURE',
        'INVENTORY_ADJUST',
        'INVENTORY_COST_VIEW',
        'INVENTORY_RECONCILE',
        'ORDER_CANCEL',
        'ORDER_REFUND',
        'PROMOTION_DELETE',
        'SALES_REFUND_EXECUTE',
        'SALES_RETURN_REFUND_APPROVE',
        'STOCK_DISPOSAL_APPROVE'
  );

UPDATE authorization_schema.permissions
SET grant_classification = 'REDELEGABLE'
WHERE grant_classification IS NULL
  AND code IN (
        'CASH_SHIFT_FUND',
        'CUSTOMER_DIRECTORY',
        'CUSTOMER_OPERATION',
        'INVENTORY_READ',
        'INVENTORY_RECEIVE',
        'INVENTORY_TRANSFER',
        'LOYALTY_DIRECTORY',
        'LOYALTY_OPERATION',
        'ORDER_CREATE',
        'ORDER_PAYMENT_CONFIRM',
        'ORDER_READ',
        'ORDER_UPDATE',
        'PROMOTION_CREATE',
        'PROMOTION_READ',
        'PROMOTION_UPDATE',
        'SALES_RETURN_INSPECT',
        'SALES_RETURN_REQUEST_CREATE',
        'SUPPLIER_DIRECTORY',
        'SUPPLIER_OPERATION'
  );
