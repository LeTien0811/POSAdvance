-- DEC-ACC-03: mapping tài khoản ghi sổ theo phiên bản, hiệu lực nửa mở.
-- Additive: chưa có dòng APPROVED thì code giữ mapping giới hạn hiện tại.
CREATE TABLE IF NOT EXISTS accounting_schema.posting_account_mappings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id VARCHAR(50) NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    policy_version VARCHAR(100) NOT NULL,
    cash_account_code VARCHAR(50) NOT NULL,
    bank_account_code VARCHAR(50) NOT NULL,
    revenue_account_code VARCHAR(50) NOT NULL,
    vat_output_account_code VARCHAR(50) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'APPROVED', 'RETIRED')),
    effective_from DATE NOT NULL,
    effective_to DATE,
    approved_by VARCHAR(100),
    approved_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_posting_mapping_version
        UNIQUE (merchant_id, event_type, policy_version),
    CONSTRAINT ck_posting_mapping_period
        CHECK (effective_to IS NULL OR effective_to > effective_from),
    CONSTRAINT ck_posting_mapping_approved
        CHECK (status <> 'APPROVED' OR (approved_by IS NOT NULL AND approved_at IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_posting_mapping_lookup
    ON accounting_schema.posting_account_mappings
       (merchant_id, event_type, status, effective_from);
