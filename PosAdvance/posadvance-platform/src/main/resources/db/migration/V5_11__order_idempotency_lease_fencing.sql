-- ==============================================================================
-- V5.11: ORDER IDEMPOTENCY LEASE FENCING & CRASH RECOVERY
-- ==============================================================================
-- Adds claim_token and generation columns to support distributed lease fencing
-- and prevent stale workers from committing side-effects after takeover.
-- ==============================================================================

ALTER TABLE order_schema.order_idempotency_keys 
ADD COLUMN IF NOT EXISTS claim_token character varying(64),
ADD COLUMN IF NOT EXISTS generation bigint NOT NULL DEFAULT 1;

CREATE INDEX IF NOT EXISTS idx_order_idempotency_reclaim
ON order_schema.order_idempotency_keys USING btree (merchant_id, status, updated_at);

