-- V5_24: Sales Return Final Disposition, Evidence Storage, Cash Disbursement Linkage, and Stock Disposal Vouchers

-- 1. Add STOCK_DISPOSAL_APPROVE permission
INSERT INTO authorization_schema.permissions (permission_id, code, resource, action, description, service_code, status, created_at, updated_at)
VALUES 
('contract-stock_disposal_approve', 'STOCK_DISPOSAL_APPROVE', 'STOCK_DISPOSAL', 'APPROVE', 'Phê duyệt tiêu hủy hàng hóa hỏng/mốc', 'POSADVANCE', 'ACTIVE', NOW(), NOW())
ON CONFLICT (code) DO NOTHING;

-- Grant STOCK_DISPOSAL_APPROVE to Store Manager and Owner only (NEVER CASHIER!)
INSERT INTO authorization_schema.role_permissions (permission_id, role_id, created_at, created_by, active)
SELECT p.permission_id, r.role_id, NOW(), 'SALES_RETURN_V2_MIGRATION', true
FROM authorization_schema.permissions p
JOIN authorization_schema.business_roles r ON r.code IN ('STORE_MANAGER')
WHERE p.code = 'STOCK_DISPOSAL_APPROVE'
ON CONFLICT DO NOTHING;

-- 2. Enhance return_case_items with explicit disposition tracking
ALTER TABLE order_schema.return_case_items 
ADD COLUMN IF NOT EXISTS disposition_status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
ADD COLUMN IF NOT EXISTS disposition_confirmed_by VARCHAR(255),
ADD COLUMN IF NOT EXISTS disposition_confirmed_at TIMESTAMP(6) WITHOUT TIME ZONE,
ADD COLUMN IF NOT EXISTS disposition_notes TEXT;

-- 3. Enhance return_evidences with binary storage metadata
ALTER TABLE order_schema.return_evidences 
ADD COLUMN IF NOT EXISTS storage_key VARCHAR(255),
ADD COLUMN IF NOT EXISTS file_size BIGINT,
ADD COLUMN IF NOT EXISTS content_type VARCHAR(128),
ADD COLUMN IF NOT EXISTS file_hash VARCHAR(64);

-- 4. Enhance return_cases with disbursement audit details
ALTER TABLE order_schema.return_cases 
ADD COLUMN IF NOT EXISTS disbursed_by VARCHAR(255),
ADD COLUMN IF NOT EXISTS disbursed_at TIMESTAMP(6) WITHOUT TIME ZONE,
ADD COLUMN IF NOT EXISTS refund_transaction_id UUID;

-- 5. Create stock_disposal_vouchers table
CREATE TABLE IF NOT EXISTS catalog_schema.stock_disposal_vouchers (
    id UUID PRIMARY KEY,
    voucher_no VARCHAR(64) NOT NULL UNIQUE,
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    return_case_id UUID,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    total_loss_amount NUMERIC(19, 4) NOT NULL DEFAULT 0,
    reason TEXT,
    approved_by VARCHAR(255),
    posted_by VARCHAR(255),
    posted_at TIMESTAMP(6) WITHOUT TIME ZONE,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_stock_disposal_store ON catalog_schema.stock_disposal_vouchers (store_id, status);

-- 6. Create stock_disposal_items table
CREATE TABLE IF NOT EXISTS catalog_schema.stock_disposal_items (
    id UUID PRIMARY KEY,
    voucher_id UUID NOT NULL REFERENCES catalog_schema.stock_disposal_vouchers(id) ON DELETE CASCADE,
    merchant_product_id VARCHAR(255) NOT NULL,
    lot_id VARCHAR(255),
    quantity NUMERIC(19, 4) NOT NULL,
    unit_cost NUMERIC(19, 4) NOT NULL,
    line_total NUMERIC(19, 4) NOT NULL,
    disposal_reason VARCHAR(255)
);

CREATE INDEX IF NOT EXISTS idx_stock_disposal_items_voucher ON catalog_schema.stock_disposal_items (voucher_id);
