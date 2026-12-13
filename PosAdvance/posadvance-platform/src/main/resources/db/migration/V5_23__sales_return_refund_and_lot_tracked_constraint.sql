-- V5_23: Sales Return & Refund Domain, Permissions, and LOT_TRACKED Constraint Hardening

-- 1. P0-A: Ensure tracking mode check constraint includes LOT_TRACKED and QUANTITY_TRACKED
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.tables 
        WHERE table_schema = 'product_schema' AND table_name = 'store_product_settings'
    ) THEN
        ALTER TABLE product_schema.store_product_settings 
        DROP CONSTRAINT IF EXISTS store_product_settings_inventory_tracking_mode_check;

        ALTER TABLE product_schema.store_product_settings 
        ADD CONSTRAINT store_product_settings_inventory_tracking_mode_check 
        CHECK (inventory_tracking_mode IN ('TRACKED', 'UNTRACKED', 'BATCH', 'LOT_TRACKED', 'QUANTITY_TRACKED'));
    END IF;
END $$;

-- 2. Add Granular Sales Return & Refund Permissions
INSERT INTO authorization_schema.permissions (permission_id, code, resource, action, description, service_code, status, created_at, updated_at)
VALUES 
('contract-sales_return_request_create', 'SALES_RETURN_REQUEST_CREATE', 'SALES_RETURN', 'REQUEST_CREATE', 'Tạo yêu cầu trả hàng', 'POSADVANCE', 'ACTIVE', NOW(), NOW()),
('contract-sales_return_inspect', 'SALES_RETURN_INSPECT', 'SALES_RETURN', 'INSPECT', 'Kiểm tra và đánh giá hàng trả', 'POSADVANCE', 'ACTIVE', NOW(), NOW()),
('contract-sales_return_refund_approve', 'SALES_RETURN_REFUND_APPROVE', 'SALES_RETURN', 'REFUND_APPROVE', 'Phê duyệt hoàn tiền trả hàng', 'POSADVANCE', 'ACTIVE', NOW(), NOW()),
('contract-sales_refund_execute', 'SALES_REFUND_EXECUTE', 'SALES_REFUND', 'EXECUTE', 'Chi trả hoàn tiền', 'POSADVANCE', 'ACTIVE', NOW(), NOW())
ON CONFLICT (code) DO NOTHING;

-- Scoped Role-Permission Bindings:
-- Cashiers: Can create return requests and execute refunds once approved
INSERT INTO authorization_schema.role_permissions (permission_id, role_id, created_at, created_by, active)
SELECT p.permission_id, r.role_id, NOW(), 'SALES_RETURN_MIGRATION', true
FROM authorization_schema.permissions p
JOIN authorization_schema.business_roles r ON r.code IN ('CASHIER', 'CASHIER_A', 'CASHIER_B', 'STORE_MANAGER')
WHERE p.code IN ('SALES_RETURN_REQUEST_CREATE', 'SALES_REFUND_EXECUTE')
ON CONFLICT DO NOTHING;

-- Store Manager: Can inspect returned goods and approve refunds (NEVER CASHIER!)
INSERT INTO authorization_schema.role_permissions (permission_id, role_id, created_at, created_by, active)
SELECT p.permission_id, r.role_id, NOW(), 'SALES_RETURN_MIGRATION', true
FROM authorization_schema.permissions p
JOIN authorization_schema.business_roles r ON r.code IN ('STORE_MANAGER')
WHERE p.code IN ('SALES_RETURN_INSPECT', 'SALES_RETURN_REFUND_APPROVE')
ON CONFLICT DO NOTHING;

-- 3. Extend orders table with return_status
ALTER TABLE order_schema.orders 
ADD COLUMN IF NOT EXISTS return_status VARCHAR(32) NOT NULL DEFAULT 'NOT_RETURNED';

-- 4. Create return_cases table
CREATE TABLE IF NOT EXISTS order_schema.return_cases (
    id UUID PRIMARY KEY,
    return_no VARCHAR(64) NOT NULL UNIQUE,
    order_id UUID NOT NULL REFERENCES order_schema.orders(id),
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    return_status VARCHAR(32) NOT NULL DEFAULT 'REQUESTED',
    refund_status VARCHAR(32) NOT NULL DEFAULT 'NOT_REQUESTED',
    refund_requested BOOLEAN NOT NULL DEFAULT false,
    requested_amount NUMERIC(19, 4) NOT NULL DEFAULT 0,
    approved_refund_amount NUMERIC(19, 4) NOT NULL DEFAULT 0,
    actual_refunded_amount NUMERIC(19, 4) NOT NULL DEFAULT 0,
    requested_by VARCHAR(255) NOT NULL,
    approved_by VARCHAR(255),
    rejected_by VARCHAR(255),
    rejection_reason TEXT,
    reason TEXT,
    requested_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    approved_at TIMESTAMP(6) WITHOUT TIME ZONE,
    completed_at TIMESTAMP(6) WITHOUT TIME ZONE,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_return_cases_merchant_store ON order_schema.return_cases (merchant_id, store_id);
CREATE INDEX IF NOT EXISTS idx_return_cases_order_id ON order_schema.return_cases (order_id);

-- 5. Create return_case_items table
CREATE TABLE IF NOT EXISTS order_schema.return_case_items (
    id UUID PRIMARY KEY,
    return_case_id UUID NOT NULL REFERENCES order_schema.return_cases(id) ON DELETE CASCADE,
    order_item_id UUID NOT NULL REFERENCES order_schema.order_items(id),
    merchant_product_id VARCHAR(255) NOT NULL,
    lot_id VARCHAR(255),
    requested_qty NUMERIC(19, 4) NOT NULL,
    received_qty NUMERIC(19, 4) NOT NULL DEFAULT 0,
    unit_price NUMERIC(19, 4) NOT NULL,
    unit_cost NUMERIC(19, 4) NOT NULL DEFAULT 0,
    line_total NUMERIC(19, 4) NOT NULL,
    disposition VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_return_case_items_case ON order_schema.return_case_items (return_case_id);
CREATE INDEX IF NOT EXISTS idx_return_case_items_order_item ON order_schema.return_case_items (order_item_id);

-- 6. Create return_inspections table
CREATE TABLE IF NOT EXISTS order_schema.return_inspections (
    id UUID PRIMARY KEY,
    return_case_item_id UUID NOT NULL REFERENCES order_schema.return_case_items(id) ON DELETE CASCADE,
    condition VARCHAR(32) NOT NULL,
    fault_type VARCHAR(32) NOT NULL,
    inspector_membership_id VARCHAR(255) NOT NULL,
    notes TEXT,
    inspected_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_return_inspections_item ON order_schema.return_inspections (return_case_item_id);

-- 7. Create return_evidences table
CREATE TABLE IF NOT EXISTS order_schema.return_evidences (
    id UUID PRIMARY KEY,
    return_case_id UUID NOT NULL REFERENCES order_schema.return_cases(id) ON DELETE CASCADE,
    return_case_item_id UUID REFERENCES order_schema.return_case_items(id) ON DELETE CASCADE,
    evidence_type VARCHAR(32) NOT NULL,
    file_url TEXT NOT NULL,
    uploaded_by VARCHAR(255) NOT NULL,
    uploaded_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_return_evidences_case ON order_schema.return_evidences (return_case_id);
