-- ============================================================================
-- V5_8__create_finance_payment_audit_exceptions.sql
-- Create payment_audit_exceptions table for durable payment exception tracking
-- and manual reconciliation lifecycle management in PosAdvance Finance Module.
-- ============================================================================

CREATE TABLE IF NOT EXISTS finance_schema.payment_audit_exceptions (
    id UUID NOT NULL,
    merchant_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    payment_transaction_id UUID NOT NULL REFERENCES finance_schema.payment_transactions(id),
    order_id VARCHAR(255) NOT NULL,
    provider_reference BIGINT,
    amount NUMERIC(19, 4) NOT NULL,
    exception_type VARCHAR(100) NOT NULL,
    resolution_status VARCHAR(50) NOT NULL DEFAULT 'OPEN',
    detected_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolution_actor VARCHAR(255),
    resolved_at TIMESTAMP WITHOUT TIME ZONE,
    audit_note TEXT,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_payment_audit_exceptions PRIMARY KEY (id),
    CONSTRAINT uk_payment_audit_tx_type UNIQUE (payment_transaction_id, exception_type)
);

CREATE INDEX IF NOT EXISTS idx_payment_audit_merchant_store ON finance_schema.payment_audit_exceptions(merchant_id, store_id);
CREATE INDEX IF NOT EXISTS idx_payment_audit_resolution_status ON finance_schema.payment_audit_exceptions(resolution_status);
CREATE INDEX IF NOT EXISTS idx_payment_audit_order ON finance_schema.payment_audit_exceptions(order_id);
CREATE INDEX IF NOT EXISTS idx_payment_audit_detected_at ON finance_schema.payment_audit_exceptions(detected_at DESC);

