-- V5_22: Advanced V2 - Category Tree, Store Category Bindings, Resource Sharing Grants, Stock Lots, Lot Balances, and Lot Allocations

-- 1. Category Tree Enhancement
ALTER TABLE catalog_schema.product_categories 
ADD COLUMN IF NOT EXISTS parent_category_id VARCHAR(255);

ALTER TABLE catalog_schema.product_categories 
ADD COLUMN IF NOT EXISTS description TEXT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.table_constraints 
        WHERE constraint_name = 'fk_product_categories_parent' 
        AND table_schema = 'catalog_schema'
    ) THEN
        ALTER TABLE catalog_schema.product_categories 
        ADD CONSTRAINT fk_product_categories_parent 
        FOREIGN KEY (parent_category_id) REFERENCES catalog_schema.product_categories(category_id) ON DELETE SET NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_product_categories_parent ON catalog_schema.product_categories (parent_category_id);
CREATE INDEX IF NOT EXISTS idx_product_categories_scope_merchant ON catalog_schema.product_categories (scope, merchant_id);

-- 2. Store Category Bindings (Category Adoption)
CREATE TABLE IF NOT EXISTS catalog_schema.store_category_bindings (
    binding_id VARCHAR(255) PRIMARY KEY,
    source_category_id VARCHAR(255) NOT NULL REFERENCES catalog_schema.product_categories(category_id) ON DELETE CASCADE,
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    local_parent_id VARCHAR(255),
    local_name VARCHAR(120) NOT NULL,
    local_description TEXT,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    source_version BIGINT NOT NULL DEFAULT 0,
    local_version BIGINT NOT NULL DEFAULT 0,
    last_synced_version BIGINT NOT NULL DEFAULT 0,
    adoption_mode VARCHAR(32) NOT NULL DEFAULT 'SINGLE',
    sync_subscription BOOLEAN NOT NULL DEFAULT false,
    sort_order INT NOT NULL DEFAULT 0,
    adopted_by_membership_id VARCHAR(255),
    adopted_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_store_category_binding UNIQUE (store_id, source_category_id)
);

CREATE INDEX IF NOT EXISTS idx_store_cat_bindings_store ON catalog_schema.store_category_bindings (store_id, status);

-- 3. Resource Sharing Grants
CREATE TABLE IF NOT EXISTS authorization_schema.resource_sharing_grants (
    grant_id VARCHAR(255) PRIMARY KEY,
    resource_type VARCHAR(32) NOT NULL,
    resource_id VARCHAR(255) NOT NULL,
    owner_scope VARCHAR(16) NOT NULL,
    owner_id VARCHAR(255) NOT NULL,
    target_scope VARCHAR(16) NOT NULL,
    target_id VARCHAR(255),
    allowed_actions VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    valid_from TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    valid_until TIMESTAMP(6) WITHOUT TIME ZONE,
    created_by VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_sharing_grants_target ON authorization_schema.resource_sharing_grants (resource_type, resource_id, target_scope, status);

-- 4. Stock Lots
CREATE TABLE IF NOT EXISTS catalog_schema.stock_lots (
    lot_id VARCHAR(255) PRIMARY KEY,
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    merchant_product_id VARCHAR(255) NOT NULL,
    lot_code VARCHAR(64) NOT NULL,
    receipt_id VARCHAR(255),
    receipt_item_id VARCHAR(255),
    supplier_name VARCHAR(255),
    received_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    manufactured_at TIMESTAMP(6) WITHOUT TIME ZONE,
    expiry_at TIMESTAMP(6) WITHOUT TIME ZONE,
    initial_qty NUMERIC(15, 4) NOT NULL,
    unit_cost NUMERIC(15, 4) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_stock_lots_store_prod_code UNIQUE (store_id, merchant_product_id, lot_code)
);

CREATE INDEX IF NOT EXISTS idx_stock_lots_lookup ON catalog_schema.stock_lots (store_id, merchant_product_id, status, expiry_at);

-- 5. Lot Balances
CREATE TABLE IF NOT EXISTS catalog_schema.lot_balances (
    lot_balance_id VARCHAR(255) PRIMARY KEY,
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    lot_id VARCHAR(255) NOT NULL REFERENCES catalog_schema.stock_lots(lot_id) ON DELETE CASCADE,
    merchant_product_id VARCHAR(255) NOT NULL,
    on_hand_qty NUMERIC(15, 4) NOT NULL DEFAULT 0,
    reserved_qty NUMERIC(15, 4) NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_lot_balances_lot UNIQUE (lot_id)
);

CREATE INDEX IF NOT EXISTS idx_lot_balances_store_prod ON catalog_schema.lot_balances (store_id, merchant_product_id, on_hand_qty);

-- 6. Store Lot Priorities
CREATE TABLE IF NOT EXISTS catalog_schema.store_lot_priorities (
    priority_id VARCHAR(255) PRIMARY KEY,
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    merchant_product_id VARCHAR(255) NOT NULL,
    lot_id VARCHAR(255) NOT NULL REFERENCES catalog_schema.stock_lots(lot_id) ON DELETE CASCADE,
    priority_rank INT NOT NULL DEFAULT 1,
    is_active BOOLEAN NOT NULL DEFAULT true,
    reason VARCHAR(255),
    created_by VARCHAR(255),
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_store_lot_priority UNIQUE (store_id, merchant_product_id, lot_id)
);

-- 7. Order Lot Allocations
CREATE TABLE IF NOT EXISTS order_schema.order_lot_allocations (
    allocation_id VARCHAR(255) PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES order_schema.orders(id) ON DELETE CASCADE,
    order_item_id UUID NOT NULL,
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    merchant_product_id VARCHAR(255) NOT NULL,
    lot_id VARCHAR(255) NOT NULL REFERENCES catalog_schema.stock_lots(lot_id),
    allocated_qty NUMERIC(15, 4) NOT NULL,
    unit_cost NUMERIC(15, 4) NOT NULL,
    picking_policy VARCHAR(32) NOT NULL DEFAULT 'FEFO',
    certainty_level VARCHAR(32) NOT NULL DEFAULT 'POLICY_ASSUMED',
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_order_lot_alloc_order ON order_schema.order_lot_allocations (order_id);
