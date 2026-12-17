-- WP-03-RBAC-FINAL R2: Owner-approved full in-branch business operations.
-- Forward-only: V5.112 is already applied in LOC04.
-- Explicit allowlists, not a wildcard scope grant. Do not grant system pricing,
-- CATALOG system mutations, machine.* or service/system-only codes.
-- Existing canonical scope/classification must match the reviewed catalogue.
-- Protected owner grants do not imply permission to redelegate; runtime policy remains.
-- Compatibility codes below are confirmed current controller consumers or
-- existing V5.70/V5.71 owner baseline; missing rows are owner-only, unclassified
-- for delegation pending canonical reconciliation. No changes to other roles.
SET LOCAL lock_timeout = '5s';
LOCK TABLE authorization_schema.business_roles, authorization_schema.permissions,
           authorization_schema.role_permissions_assignment IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE wp03_r2_canonical (
    code text PRIMARY KEY, permission_scope text NOT NULL
) ON COMMIT DROP;
INSERT INTO wp03_r2_canonical VALUES
 ('BUSINESS_REPORT_READ','MERCHANT'),
 ('CATEGORY_CREATE','MERCHANT'),
 ('CATEGORY_DELETE','MERCHANT'),
 ('CATEGORY_READ','MERCHANT'),
 ('CATEGORY_UPDATE','MERCHANT'),
 ('CUSTOMER_DIRECTORY','MERCHANT'),
 ('CUSTOMER_OPERATION','MERCHANT'),
 ('FINANCE_BANK_MANAGE','MERCHANT'),
 ('FINANCE_BANK_VIEW','MERCHANT'),
 ('FINANCE_BANK_VIEW_FULL','MERCHANT'),
 ('FINANCE_EXPORT','MERCHANT'),
 ('FINANCE_RECONCILE','MERCHANT'),
 ('FINANCE_VIEW','MERCHANT'),
 ('LOYALTY_DIRECTORY','MERCHANT'),
 ('LOYALTY_OPERATION','MERCHANT'),
 ('PRICING_CREATE','MERCHANT'),
 ('PRICING_DELETE','MERCHANT'),
 ('PRICING_MERCHANT_UPDATE','MERCHANT'),
 ('PRICING_READ','MERCHANT'),
 ('PRICING_UPDATE','MERCHANT'),
 ('PRODUCT_CREATE','MERCHANT'),
 ('PRODUCT_DELETE','MERCHANT'),
 ('PRODUCT_READ','MERCHANT'),
 ('PRODUCT_UPDATE','MERCHANT'),
 ('PROMOTION_CREATE','MERCHANT'),
 ('PROMOTION_DELETE','MERCHANT'),
 ('PROMOTION_READ','MERCHANT'),
 ('PROMOTION_UPDATE','MERCHANT'),
 ('ROLE_ASSIGN','MERCHANT'),
 ('ROLE_AUDIT_READ','MERCHANT'),
 ('ROLE_CREATE','MERCHANT'),
 ('ROLE_DELEGATE','MERCHANT'),
 ('ROLE_READ','MERCHANT'),
 ('ROLE_STATUS_UPDATE','MERCHANT'),
 ('ROLE_STEWARDSHIP_TRANSFER','MERCHANT'),
 ('ROLE_UPDATE','MERCHANT'),
 ('STAFF_CREATE_REQUEST','MERCHANT'),
 ('STAFF_DISCIPLINE_APPROVE','MERCHANT'),
 ('STAFF_DISCIPLINE_CREATE','MERCHANT'),
 ('STAFF_MANAGE','MERCHANT'),
 ('STAFF_PROMOTION_APPROVE','MERCHANT'),
 ('STAFF_PROMOTION_REQUEST','MERCHANT'),
 ('STAFF_READ','MERCHANT'),
 ('STAFF_TRANSFER_APPROVE','MERCHANT'),
 ('STAFF_TRANSFER_REQUEST','MERCHANT'),
 ('SUPPLIER_DIRECTORY','MERCHANT'),
 ('SUPPLIER_OPERATION','MERCHANT'),
 ('TAX_APPROVE','MERCHANT'),
 ('TAX_CREATE','MERCHANT'),
 ('TAX_READ','MERCHANT'),
 ('TAX_REPORT','MERCHANT'),
 ('TAX_REVOKE','MERCHANT'),
 ('TAX_UPDATE','MERCHANT'),
 ('ACCOUNTING_POSTING_RETRY','MERCHANT'),
 ('ACCOUNTING_RECONCILIATION','MERCHANT'),
 ('ACCOUNTING_REPORT','MERCHANT'),
 ('ACCOUNTING_LEDGER_MANAGEMENT','MERCHANT'),
 ('BULK_PRICE_MANAGEMENT','MERCHANT'),
 ('CATEGORY_ADOPTION','MERCHANT'),
 ('MEMBERSHIP_INVITATION','MERCHANT'),
 ('PAYMENT_OPERATION','MERCHANT'),
 ('PRICE_SCHEDULING','MERCHANT'),
 ('PRODUCT_ADOPTION','MERCHANT'),
 ('PRODUCT_TEMPLATE_READ','MERCHANT'),
 ('CASH_SHIFT_FLOAT_CONFIGURE','STORE'),
 ('CASH_SHIFT_FUND','STORE'),
 ('FINANCE_STORE_VIEW','STORE'),
 ('INVENTORY_ADJUST','STORE'),
 ('INVENTORY_COST_VIEW','STORE'),
 ('INVENTORY_LOT_MANAGEMENT','STORE'),
 ('INVENTORY_MOVEMENT_HISTORY','STORE'),
 ('INVENTORY_READ','STORE'),
 ('INVENTORY_RECEIVE','STORE'),
 ('INVENTORY_RECONCILE','STORE'),
 ('INVENTORY_TRANSFER','STORE'),
 ('ORDER_CANCEL','STORE'),
 ('ORDER_CREATE','STORE'),
 ('ORDER_PAYMENT_CONFIRM','STORE'),
 ('ORDER_PAYMENT_CONFIRM_OWN','STORE'),
 ('ORDER_READ','STORE'),
 ('ORDER_READ_OWN','STORE'),
 ('ORDER_READ_STORE','STORE'),
 ('ORDER_REFUND','STORE'),
 ('ORDER_UPDATE','STORE'),
 ('PRICING_STORE_UPDATE','STORE'),
 ('SALES_REFUND_EXECUTE','STORE'),
 ('SALES_RETURN_INSPECT','STORE'),
 ('SALES_RETURN_REFUND_APPROVE','STORE'),
 ('SALES_RETURN_REQUEST_CREATE','STORE'),
 ('STOCK_DISPOSAL_APPROVE','STORE'),
 ('STOCK_ISSUE_MANAGEMENT','STORE'),
 ('STOCKTAKE_MANAGEMENT','STORE'),
 ('STORE_PRODUCT_CREATE','STORE'),
 ('STORE_PRODUCT_DELETE','STORE'),
 ('STORE_PRODUCT_OVERRIDE','STORE'),
 ('STORE_PRODUCT_READ','STORE'),
 ('STORE_PRODUCT_UPDATE','STORE'),
 ('STORE_READ','STORE'),
 ('STORE_UPDATE','STORE');

CREATE TEMP TABLE wp03_r2_compat (
    code text PRIMARY KEY, resource text NOT NULL, action text NOT NULL,
    permission_scope text NOT NULL
) ON COMMIT DROP;
INSERT INTO wp03_r2_compat VALUES
 ('PRICE_CATALOG','PRICE','CATALOG','MERCHANT'),
 ('PRICE_MANAGEMENT','PRICE','MANAGEMENT','MERCHANT'),
 ('PROMOTION_CATALOG','PROMOTION','CATALOG','MERCHANT'),
 ('PROMOTION_MANAGEMENT','PROMOTION','MANAGEMENT','MERCHANT'),
 ('MERCHANT_DIRECTORY','MERCHANT','DIRECTORY','MERCHANT'),
 ('MERCHANT_MANAGEMENT','MERCHANT','MANAGEMENT','MERCHANT'),
 ('STORE_DIRECTORY','STORE','DIRECTORY','MERCHANT'),
 ('STORE_MANAGEMENT','STORE','MANAGEMENT','MERCHANT'),
 ('STORE_LIFECYCLE_MANAGEMENT','STORE','LIFECYCLE_MANAGEMENT','MERCHANT'),
 ('INVENTORY_OVERVIEW','INVENTORY','OVERVIEW','STORE'),
 ('INVENTORY_REPORT','INVENTORY','REPORT','STORE'),
 ('STOCK_DOCUMENT_HISTORY','INVENTORY','DOCUMENT_HISTORY','STORE'),
 ('STOCK_RECEIPT_MANAGEMENT','INVENTORY','RECEIPT_MANAGEMENT','STORE'),
 ('PAYMENT_DIRECTORY','FINANCE','DIRECTORY','MERCHANT'),
 ('PAYMENT_CONFIGURATION','FINANCE','CONFIGURATION','MERCHANT'),
 ('ROLE_DIRECTORY','ROLE','DIRECTORY','MERCHANT'),
 ('ROLE_MANAGEMENT','ROLE','MANAGEMENT','MERCHANT'),
 ('CASH_SHIFT_MANAGEMENT','CASH_SHIFT','MANAGEMENT','STORE'),
 ('CASH_SHIFT_RECONCILIATION','CASH_SHIFT','RECONCILIATION','STORE'),
 ('OPERATIONAL_SHIFT_EXEMPT','STORE','OPERATIONAL_SHIFT_EXEMPT','STORE');

-- PRICE_CATALOG is already seeded by V5.70, and cash shift permissions
-- are seeded by V5.71. Do not change metadata or resurrect inactive rows.
INSERT INTO authorization_schema.permissions
    (permission_id,code,resource,action,service_code,description,status,
     permission_scope,delegable,grant_classification,created_at,updated_at)
SELECT 'wp03-r2-' || lower(code), code, resource, action, 'POSADVANCE', code,
       'ACTIVE', permission_scope, false, NULL, now(), now()
FROM wp03_r2_compat
ON CONFLICT (code) DO NOTHING;

DO $$
DECLARE owner_role_id text;
DECLARE missing_codes text;
BEGIN
    SELECT role_id INTO STRICT owner_role_id FROM authorization_schema.business_roles
    WHERE code='GROUP_OWNER' AND merchant_id IS NULL AND owner_id IS NULL
      AND owner_scope='SYSTEM' AND role_scope='GROUP' AND initial_role
      AND status='ACTIVE' AND NOT is_system_role AND NOT system_assignable;

    INSERT INTO authorization_schema.role_permissions_assignment
        (role_permission_id,role_id,permission_id,active,created_at,created_by)
    SELECT gen_random_uuid()::text,owner_role_id,p.permission_id,true,now(),'WP03-RBAC-R2'
    FROM wp03_r2_canonical a
    JOIN authorization_schema.permissions p ON p.code=a.code
      AND p.permission_scope=a.permission_scope AND p.status='ACTIVE'
      AND p.grant_classification IN ('REDELEGABLE','PROTECTED')
    ON CONFLICT (role_id,permission_id) DO NOTHING;

    INSERT INTO authorization_schema.role_permissions_assignment
        (role_permission_id,role_id,permission_id,active,created_at,created_by)
    SELECT gen_random_uuid()::text,owner_role_id,p.permission_id,true,now(),'WP03-RBAC-R2'
    FROM wp03_r2_compat a
    JOIN authorization_schema.permissions p ON p.code=a.code
      AND p.permission_scope=a.permission_scope AND p.status='ACTIVE'
      AND p.resource=a.resource AND p.action=a.action
      AND (p.grant_classification IS NULL OR p.grant_classification IN ('REDELEGABLE','PROTECTED'))
    ON CONFLICT (role_id,permission_id) DO NOTHING;

    SELECT string_agg(a.code, ', ' ORDER BY a.code) INTO missing_codes
    FROM (SELECT code,permission_scope FROM wp03_r2_canonical UNION ALL
          SELECT code,permission_scope FROM wp03_r2_compat) a
    WHERE NOT EXISTS (
      SELECT 1 FROM authorization_schema.permissions p
      JOIN authorization_schema.role_permissions_assignment l ON l.permission_id=p.permission_id
      WHERE p.code=a.code AND p.permission_scope=a.permission_scope
        AND p.status='ACTIVE' AND l.role_id=owner_role_id AND l.active
    );
    IF missing_codes IS NOT NULL THEN
        RAISE NOTICE 'WP03 R2 owner grants unresolved (metadata conflict, missing or revoked): %', missing_codes;
    END IF;
END $$;
