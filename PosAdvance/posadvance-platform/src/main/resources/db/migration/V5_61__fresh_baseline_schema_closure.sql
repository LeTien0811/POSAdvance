-- L02.2 Schema closure: closes entity-vs-migration drift for fresh & legacy compatibility
CREATE SCHEMA IF NOT EXISTS accounting_schema;
CREATE SCHEMA IF NOT EXISTS admin_schema;
CREATE SCHEMA IF NOT EXISTS authorization_schema;
CREATE SCHEMA IF NOT EXISTS catalog_schema;
CREATE SCHEMA IF NOT EXISTS category_schema;
CREATE SCHEMA IF NOT EXISTS customer_schema;
CREATE SCHEMA IF NOT EXISTS document_schema;
CREATE SCHEMA IF NOT EXISTS finance_schema;
CREATE SCHEMA IF NOT EXISTS group_schema;
CREATE SCHEMA IF NOT EXISTS loyalty_schema;
CREATE SCHEMA IF NOT EXISTS membership_schema;
CREATE SCHEMA IF NOT EXISTS merchants_schema;
CREATE SCHEMA IF NOT EXISTS notification_schema;
CREATE SCHEMA IF NOT EXISTS order_schema;
CREATE SCHEMA IF NOT EXISTS policy_schema;
CREATE SCHEMA IF NOT EXISTS product_schema;
CREATE SCHEMA IF NOT EXISTS store_schema;
CREATE SCHEMA IF NOT EXISTS supplier_schema;
CREATE SCHEMA IF NOT EXISTS workflow_schema;

CREATE TABLE IF NOT EXISTS authorization_schema.role_permissions_assignment (active boolean not null, created_at timestamp(6) not null, created_by varchar(255), permission_id varchar(255) not null, role_id varchar(255) not null, role_permission_id varchar(255) not null, primary key (role_permission_id), unique (role_id, permission_id));

CREATE TABLE IF NOT EXISTS catalog_schema.cart_line_price_evaluations (quantity numeric(19,4) not null, evaluated_at timestamp(6) with time zone not null, quantity_revision bigint not null, id varchar(255) not null, quote_json text not null, snapshot_id varchar(255) not null, primary key (id), constraint uq_cart_price_evaluation_revision unique (snapshot_id, quantity_revision));

CREATE TABLE IF NOT EXISTS catalog_schema.cart_line_price_snapshots (issued_at timestamp(6) with time zone not null, cart_id varchar(255) not null, id varchar(255) not null, line_id varchar(255) not null, merchant_id varchar(255) not null, product_id varchar(255) not null, quote_json text not null, store_id varchar(255) not null, unit_code varchar(255) not null, primary key (id), constraint uq_cart_line_price_snapshot unique (merchant_id, store_id, cart_id, line_id));

CREATE TABLE IF NOT EXISTS catalog_schema.price_adoptions (adopted_at timestamp(6) with time zone not null, last_local_version bigint not null, last_source_version bigint not null, updated_at timestamp(6) with time zone not null, version bigint not null, state varchar(16) not null check ((state in ('COPIED','SUBSCRIBED','STOPPED'))), mode varchar(32) not null check ((mode in ('COPY_ONLY','AUTO_SYNC','APPROVAL_REQUIRED'))), stop_reason varchar(64), adopted_by varchar(255) not null, grant_id varchar(255) not null, id varchar(255) not null, local_price_id varchar(255) not null, merchant_id varchar(255) not null, merchant_product_id varchar(255) not null, source_price_id varchar(255) not null, source_store_id varchar(255) not null, target_store_id varchar(255) not null, updated_by varchar(255) not null, primary key (id), constraint uq_price_adoption_target unique (merchant_id, target_store_id, merchant_product_id));

CREATE TABLE IF NOT EXISTS category_schema.categories (initial_category boolean, sort_order integer not null, created_at timestamp(6) not null, updated_at timestamp(6) not null, version bigint not null, status varchar(16) not null, activity_code varchar(50), code varchar(64) not null, name varchar(120) not null, category_id varchar(255) not null, description varchar(255), primary key (category_id));

CREATE TABLE IF NOT EXISTS category_schema.merchant_categories_assignment (created_at timestamp(6) not null, updated_at timestamp(6) not null, category_id varchar(255), created_by_id varchar(255), merchant_categories_assignment_id varchar(255) not null, merchant_id varchar(255), product_categories_assignment_id varchar(255) not null, product_id varchar(255), updated_by_id varchar(255), primary key (merchant_categories_assignment_id), constraint uk_mca_merchant_category unique (merchant_id, category_id));

CREATE TABLE IF NOT EXISTS order_schema.cart_events (cart_version bigint not null, occurred_at timestamp(6) with time zone not null, cart_id uuid not null, id uuid not null, membership_domain varchar(32) not null, action varchar(40) not null, actor_id varchar(255) not null, membership_id varchar(255) not null, primary key (id));

CREATE TABLE IF NOT EXISTS order_schema.cart_lines (initial_quantity numeric(19,4) not null, quantity numeric(19,4) not null, evaluation_revision bigint not null, quantity_revision bigint not null, version bigint not null, cart_id uuid not null, configuration_id uuid, id uuid not null, status varchar(32) not null, request_key varchar(120) not null, evaluation_id varchar(255), product_id varchar(255) not null, snapshot_id varchar(255), primary key (id));

CREATE TABLE IF NOT EXISTS order_schema.cart_preparations (cart_version bigint not null, created_at timestamp(6) with time zone not null, cart_id uuid not null, id uuid not null, evidence_json text not null, primary key (id));

CREATE TABLE IF NOT EXISTS order_schema.carts (created_at timestamp(6) with time zone not null, expires_at timestamp(6) with time zone, row_version bigint not null, terminal_from_version bigint, updated_at timestamp(6) with time zone not null, version bigint not null, id uuid not null, order_id uuid, preparation_id uuid, membership_domain varchar(32) not null, status varchar(32) not null, request_key varchar(120) not null, creator_id varchar(255) not null, customer_id varchar(255), initial_customer_id varchar(255), membership_id varchar(255) not null, merchant_id varchar(255) not null, store_id varchar(255) not null, primary key (id));

CREATE TABLE IF NOT EXISTS product_schema.merchant_product_assignment (track_inventory boolean not null, created_at timestamp(6) not null, updated_at timestamp(6) not null, created_by varchar(255), merchant_id varchar(255) not null, merchant_product_assignment_id varchar(255) not null, product_id varchar(255) not null, updated_by varchar(255), primary key (merchant_product_assignment_id), constraint uk_mpa_merchant_product unique (merchant_id, product_id));

CREATE TABLE IF NOT EXISTS product_schema.products (created_at timestamp(6) not null, updated_at timestamp(6) not null, version bigint not null, status varchar(16) not null, vat_classification varchar(16), unit_code varchar(24) not null, barcode varchar(64), sku varchar(64), name varchar(200) not null, description TEXT, initial_product varchar(255), product_id varchar(255) not null, primary key (product_id));

CREATE TABLE IF NOT EXISTS store_schema.native_identity_state (role_required boolean not null, lease_until timestamp(6) with time zone, revision bigint not null, synchronized_revision bigint not null, updated_at timestamp(6) with time zone, version bigint not null, phase varchar(32) not null, operation_reference varchar(128), keycloak_user_id varchar(255) not null, lease_token varchar(255), primary key (keycloak_user_id));

CREATE TABLE IF NOT EXISTS store_schema.store_audit (occurred_at timestamp(6) with time zone not null, action varchar(255) not null, actor_domain varchar(255) not null, actor_membership_id varchar(255) not null, audit_id varchar(255) not null, merchant_id_at_action varchar(255) not null, reason text, resource_id varchar(255) not null, resource_type varchar(255) not null, stores_id varchar(255) not null, trace_id varchar(255), after_data jsonb, before_data jsonb, primary key (audit_id));

CREATE TABLE IF NOT EXISTS store_schema.store_configuration (version integer not null, created_at timestamp(6) not null, updated_at timestamp(6) not null, configuration_id varchar(255) not null, inventory_tracking_mode varchar(255) not null, receipt_footer varchar(255), receipt_header varchar(255), store_id varchar(255) not null, updated_by varchar(255) not null, updated_by_domain varchar(255) not null, primary key (configuration_id), constraint uk_store_configuration_store unique (store_id));

ALTER TABLE authorization_schema.authorization_decisions ADD COLUMN IF NOT EXISTS membership_scope varchar(255);
ALTER TABLE authorization_schema.business_roles ADD COLUMN IF NOT EXISTS created_by_domain varchar(255);
ALTER TABLE authorization_schema.business_roles ADD COLUMN IF NOT EXISTS source_role_id varchar(255);
ALTER TABLE authorization_schema.permissions ADD COLUMN IF NOT EXISTS permission_scope varchar(20) check ((permission_scope in ('SYSTEM','STORE','MERCHANT','GROUP','BUSINESS')));
ALTER TABLE catalog_schema.inventory_movements ADD COLUMN IF NOT EXISTS line_cogs numeric(19,4);
ALTER TABLE catalog_schema.inventory_movements ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE catalog_schema.inventory_movements ADD COLUMN IF NOT EXISTS reservation_id uuid;
ALTER TABLE catalog_schema.inventory_movements ADD COLUMN IF NOT EXISTS costing_method varchar(255);
ALTER TABLE catalog_schema.lot_balances ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE catalog_schema.promotions ADD COLUMN IF NOT EXISTS priority integer;
ALTER TABLE catalog_schema.promotions ADD COLUMN IF NOT EXISTS conflict_policy varchar(24) check ((conflict_policy in ('BEST_PRICE','PRIORITY','STACKING')));
ALTER TABLE catalog_schema.promotions ADD COLUMN IF NOT EXISTS stacking_group varchar(64);
ALTER TABLE catalog_schema.stock_issue_items ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE catalog_schema.stock_lots ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE catalog_schema.stock_receipt_items ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE catalog_schema.stock_take_adjustment_items ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE catalog_schema.stock_transfer_items ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE catalog_schema.stock_transfer_items ADD COLUMN IF NOT EXISTS target_configuration_id uuid;
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS binding_version bigint;
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS version bigint;
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS accepted_store_assignment_id varchar(255);
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS approval_request_id varchar(255);
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS binding_id varchar(255);
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS proposal_hash text;
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS store_code varchar(255);
ALTER TABLE membership_schema.invitation ADD COLUMN IF NOT EXISTS working_scope varchar(255);
ALTER TABLE merchants_schema.merchant ADD COLUMN IF NOT EXISTS time_zone_id varchar(64);
ALTER TABLE merchants_schema.merchant_store_assignments ADD COLUMN IF NOT EXISTS revoked_at timestamp(6) with time zone;
ALTER TABLE merchants_schema.merchant_store_assignments ADD COLUMN IF NOT EXISTS version bigint;
ALTER TABLE merchants_schema.merchant_store_assignments ADD COLUMN IF NOT EXISTS assignment_id varchar(255);
ALTER TABLE order_schema.order_items ADD COLUMN IF NOT EXISTS line_cogs numeric(19,4);
ALTER TABLE order_schema.order_items ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE order_schema.order_items ADD COLUMN IF NOT EXISTS cost_evidence_status varchar(255);
ALTER TABLE order_schema.order_items ADD COLUMN IF NOT EXISTS inventory_tracking_mode varchar(255);
ALTER TABLE order_schema.order_lot_allocations ADD COLUMN IF NOT EXISTS configuration_id uuid;
ALTER TABLE order_schema.order_lot_allocations ADD COLUMN IF NOT EXISTS reservation_id uuid;
ALTER TABLE order_schema.orders ADD COLUMN IF NOT EXISTS reservation_id uuid;
ALTER TABLE order_schema.orders ADD COLUMN IF NOT EXISTS inventory_fulfillment_error varchar(255);
ALTER TABLE order_schema.orders ADD COLUMN IF NOT EXISTS inventory_fulfillment_mode varchar(255);
ALTER TABLE order_schema.orders ADD COLUMN IF NOT EXISTS inventory_fulfillment_status varchar(255);
ALTER TABLE order_schema.return_case_items ADD COLUMN IF NOT EXISTS configuration_id uuid;

ALTER TABLE catalog_schema.inventory_holds ALTER COLUMN status TYPE varchar(32);
