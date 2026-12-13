-- Preserve all legacy roles/mappings. Unknown legacy creators remain unresolved.
ALTER TABLE authorization_schema.business_roles DROP CONSTRAINT IF EXISTS ukk5bsv0jwewlpbi1exsol8gq20;
ALTER TABLE authorization_schema.business_roles ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE authorization_schema.business_roles ADD COLUMN system_assignable boolean NOT NULL DEFAULT false;
-- Existing platform-defined operational roles keep their previous assignability.
UPDATE authorization_schema.business_roles SET system_assignable = true WHERE is_system_role = true AND role_scope = 'SYSTEM' AND code IN ('CASHIER','INVENTORY_STAFF','REPORT_VIEWER','SALES_INVENTORY_STAFF','STORE_MANAGER');
CREATE UNIQUE INDEX uq_system_role_code ON authorization_schema.business_roles (code) WHERE merchant_id IS NULL;
ALTER TABLE authorization_schema.role_permissions ADD COLUMN active boolean NOT NULL DEFAULT true;
ALTER TABLE authorization_schema.membership_roles ADD COLUMN status varchar(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE authorization_schema.membership_roles ADD COLUMN revoked_at timestamp;
ALTER TABLE authorization_schema.membership_roles ADD COLUMN revoked_by varchar(255);
ALTER TABLE authorization_schema.membership_roles ADD CONSTRAINT membership_role_status_check CHECK (status IN ('ACTIVE','REVOKED'));

CREATE TABLE authorization_schema.role_change_audit (
  audit_id varchar(255) PRIMARY KEY, merchant_id varchar(255) NOT NULL,
  actor_membership_id varchar(255) NOT NULL, target_membership_id varchar(255),
  role_id varchar(255), permission_id varchar(255), action varchar(80) NOT NULL,
  before_state jsonb NOT NULL DEFAULT '{}', after_state jsonb NOT NULL DEFAULT '{}',
  reason text, correlation_id varchar(255) NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_role_audit_merchant_time ON authorization_schema.role_change_audit (merchant_id, created_at DESC);
CREATE FUNCTION authorization_schema.reject_role_audit_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Role audit is append-only'; END; $$;
CREATE TRIGGER role_audit_immutable BEFORE UPDATE OR DELETE ON authorization_schema.role_change_audit
FOR EACH ROW EXECUTE FUNCTION authorization_schema.reject_role_audit_mutation();

-- System-managed catalog additions, never created from a Merchant request.
INSERT INTO authorization_schema.permissions
 (permission_id, code, resource, action, description, service_code, status, created_at, updated_at)
SELECT 'rbac-' || lower(code), code, 'ROLE', action, description, 'AUTHORIZATION_SERVICE', 'ACTIVE', now(), now()
FROM (VALUES
 ('ROLE_CREATE','CREATE','Tạo vai trò doanh nghiệp'),
 ('ROLE_UPDATE','UPDATE','Sửa vai trò do mình quản lý'),
 ('ROLE_STATUS_UPDATE','STATUS_UPDATE','Kích hoạt hoặc vô hiệu hóa vai trò'),
 ('ROLE_AUDIT_READ','AUDIT_READ','Xem lịch sử phân quyền doanh nghiệp'),
 ('ROLE_DELEGATE','DELEGATE','Ủy quyền trong giới hạn quyền hiện tại'),
 ('ROLE_STEWARDSHIP_TRANSFER','STEWARDSHIP_TRANSFER','Owner chuyển người quản lý vai trò')
) AS catalog(code, action, description) ON CONFLICT (code) DO NOTHING;

CREATE TABLE merchants_schema.staff_invitations (
  invitation_id varchar(255) PRIMARY KEY, merchant_id varchar(255) NOT NULL,
  email varchar(320) NOT NULL, first_name varchar(120) NOT NULL, last_name varchar(120) NOT NULL,
  phone varchar(40), role_versions jsonb NOT NULL, store_ids jsonb NOT NULL,
  status varchar(30) NOT NULL CHECK (status IN ('PENDING','ACCEPTED','DECLINED','REVOKED','EXPIRED')),
  token_hash varchar(64) NOT NULL, generation varchar(255) NOT NULL,
  expires_at timestamptz NOT NULL, invited_by varchar(255) NOT NULL,
  accepted_membership_id varchar(255), accepted_identity_id varchar(255),
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
  delivery_status varchar(30) NOT NULL DEFAULT 'QUEUED', delivery_attempts integer NOT NULL DEFAULT 0,
  delivery_next_attempt_at timestamptz NOT NULL DEFAULT now(), delivery_lease_until timestamptz,
  delivery_error_code varchar(80), version bigint NOT NULL DEFAULT 0,
  membership_scope varchar(255) NULL
);
CREATE UNIQUE INDEX uq_pending_invitation_email ON merchants_schema.staff_invitations (merchant_id, lower(email)) WHERE status = 'PENDING';
CREATE INDEX idx_invitation_delivery ON merchants_schema.staff_invitations (delivery_status, delivery_next_attempt_at) WHERE status = 'PENDING';
-- A same-identity membership in another Merchant is intentionally untouched.
CREATE UNIQUE INDEX IF NOT EXISTS uq_merchant_member_email ON merchants_schema.merchant_membership (merchant_id, lower(email)) WHERE email IS NOT NULL;

-- Existing business action contracts missing from the legacy catalog; no Role grants are added.
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-business_report_read','BUSINESS_REPORT_READ','BUSINESS','REPORT_READ','BUSINESS_REPORT_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-catalog_create','CATALOG_CREATE','CATALOG','CREATE','CATALOG_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-catalog_delete','CATALOG_DELETE','CATALOG','DELETE','CATALOG_DELETE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-catalog_read','CATALOG_READ','CATALOG','READ','CATALOG_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-catalog_update','CATALOG_UPDATE','CATALOG','UPDATE','CATALOG_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-category_create','CATEGORY_CREATE','CATEGORY','CREATE','CATEGORY_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-category_delete','CATEGORY_DELETE','CATEGORY','DELETE','CATEGORY_DELETE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-category_read','CATEGORY_READ','CATEGORY','READ','CATEGORY_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-category_update','CATEGORY_UPDATE','CATEGORY','UPDATE','CATEGORY_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-finance_bank_manage','FINANCE_BANK_MANAGE','FINANCE','BANK_MANAGE','FINANCE_BANK_MANAGE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-finance_bank_view','FINANCE_BANK_VIEW','FINANCE','BANK_VIEW','FINANCE_BANK_VIEW','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-finance_bank_view_full','FINANCE_BANK_VIEW_FULL','FINANCE','BANK_VIEW_FULL','FINANCE_BANK_VIEW_FULL','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-finance_export','FINANCE_EXPORT','FINANCE','EXPORT','FINANCE_EXPORT','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-finance_reconcile','FINANCE_RECONCILE','FINANCE','RECONCILE','FINANCE_RECONCILE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-finance_store_view','FINANCE_STORE_VIEW','FINANCE','STORE_VIEW','FINANCE_STORE_VIEW','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-finance_view','FINANCE_VIEW','FINANCE','VIEW','FINANCE_VIEW','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-inventory_adjust','INVENTORY_ADJUST','INVENTORY','ADJUST','INVENTORY_ADJUST','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-inventory_cost_view','INVENTORY_COST_VIEW','INVENTORY','COST_VIEW','INVENTORY_COST_VIEW','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-inventory_read','INVENTORY_READ','INVENTORY','READ','INVENTORY_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-inventory_receive','INVENTORY_RECEIVE','INVENTORY','RECEIVE','INVENTORY_RECEIVE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-inventory_reconcile','INVENTORY_RECONCILE','INVENTORY','RECONCILE','INVENTORY_RECONCILE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-inventory_transfer','INVENTORY_TRANSFER','INVENTORY','TRANSFER','INVENTORY_TRANSFER','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-order_cancel','ORDER_CANCEL','ORDER','CANCEL','ORDER_CANCEL','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-order_create','ORDER_CREATE','ORDER','CREATE','ORDER_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-order_payment_confirm','ORDER_PAYMENT_CONFIRM','ORDER','PAYMENT_CONFIRM','ORDER_PAYMENT_CONFIRM','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-order_read','ORDER_READ','ORDER','READ','ORDER_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-pricing_create','PRICING_CREATE','PRICING','CREATE','PRICING_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-pricing_delete','PRICING_DELETE','PRICING','DELETE','PRICING_DELETE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-pricing_merchant_update','PRICING_MERCHANT_UPDATE','PRICING','MERCHANT_UPDATE','PRICING_MERCHANT_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-pricing_read','PRICING_READ','PRICING','READ','PRICING_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-pricing_store_update','PRICING_STORE_UPDATE','PRICING','STORE_UPDATE','PRICING_STORE_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-pricing_system_update','PRICING_SYSTEM_UPDATE','PRICING','SYSTEM_UPDATE','PRICING_SYSTEM_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-pricing_update','PRICING_UPDATE','PRICING','UPDATE','PRICING_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_create','PRODUCT_CREATE','PRODUCT','CREATE','PRODUCT_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_delete','PRODUCT_DELETE','PRODUCT','DELETE','PRODUCT_DELETE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_read','PRODUCT_READ','PRODUCT','READ','PRODUCT_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_template_create','PRODUCT_TEMPLATE_CREATE','PRODUCT','TEMPLATE_CREATE','PRODUCT_TEMPLATE_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_template_delete','PRODUCT_TEMPLATE_DELETE','PRODUCT','TEMPLATE_DELETE','PRODUCT_TEMPLATE_DELETE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_template_read','PRODUCT_TEMPLATE_READ','PRODUCT','TEMPLATE_READ','PRODUCT_TEMPLATE_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_template_update','PRODUCT_TEMPLATE_UPDATE','PRODUCT','TEMPLATE_UPDATE','PRODUCT_TEMPLATE_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-product_update','PRODUCT_UPDATE','PRODUCT','UPDATE','PRODUCT_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-promotion_create','PROMOTION_CREATE','PROMOTION','CREATE','PROMOTION_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-promotion_delete','PROMOTION_DELETE','PROMOTION','DELETE','PROMOTION_DELETE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-promotion_read','PROMOTION_READ','PROMOTION','READ','PROMOTION_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-promotion_update','PROMOTION_UPDATE','PROMOTION','UPDATE','PROMOTION_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-store_product_create','STORE_PRODUCT_CREATE','STORE','PRODUCT_CREATE','STORE_PRODUCT_CREATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-store_product_delete','STORE_PRODUCT_DELETE','STORE','PRODUCT_DELETE','STORE_PRODUCT_DELETE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-store_product_override','STORE_PRODUCT_OVERRIDE','STORE','PRODUCT_OVERRIDE','STORE_PRODUCT_OVERRIDE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-store_product_read','STORE_PRODUCT_READ','STORE','PRODUCT_READ','STORE_PRODUCT_READ','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
INSERT INTO authorization_schema.permissions (permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES ('contract-store_product_update','STORE_PRODUCT_UPDATE','STORE','PRODUCT_UPDATE','STORE_PRODUCT_UPDATE','POSADVANCE','ACTIVE',now(),now()) ON CONFLICT (code) DO NOTHING;
