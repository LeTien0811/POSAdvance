-- ============================================================================
-- V5_9__make_payment_audit_exceptions_tx_nullable.sql
-- Allow payment_transaction_id to be NULL in payment_audit_exceptions table.
-- Eliminates fake PaymentTransaction fabrication when audit events are recorded
-- without an established financial transaction.
-- ============================================================================

ALTER TABLE finance_schema.payment_audit_exceptions
    ALTER COLUMN payment_transaction_id DROP NOT NULL;

-- Drop previous unique constraint that mandated non-null payment_transaction_id
ALTER TABLE finance_schema.payment_audit_exceptions
    DROP CONSTRAINT IF EXISTS uk_payment_audit_tx_type;

-- Recreate partial unique index for rows with payment_transaction_id
CREATE UNIQUE INDEX IF NOT EXISTS uk_payment_audit_tx_type
    ON finance_schema.payment_audit_exceptions (payment_transaction_id, exception_type)
    WHERE payment_transaction_id IS NOT NULL;

-- Create partial unique index for rows without payment_transaction_id (order-scoped)
CREATE UNIQUE INDEX IF NOT EXISTS uk_payment_audit_order_type_null_tx
    ON finance_schema.payment_audit_exceptions (order_id, exception_type)
    WHERE payment_transaction_id IS NULL;

