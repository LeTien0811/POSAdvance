-- ==============================================================================
-- V5.10: ORDER IDEMPOTENCY ATOMIC CLAIM STATUS ENHANCEMENT
-- ==============================================================================
-- Supports 3-state lifecycle for Idempotency: IN_PROGRESS -> COMPLETED / FAILED
-- Prevents concurrent double-deduction of inventory and duplicate order creation.
-- ==============================================================================

ALTER TABLE order_schema.order_idempotency_keys 
ADD COLUMN IF NOT EXISTS status character varying(32) NOT NULL DEFAULT 'COMPLETED';

CREATE INDEX IF NOT EXISTS idx_order_idempotency_status
ON order_schema.order_idempotency_keys USING btree (merchant_id, status);

