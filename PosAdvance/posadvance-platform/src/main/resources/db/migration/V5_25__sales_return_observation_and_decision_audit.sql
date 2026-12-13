-- Forward-only additive audit fields. NOT EXECUTED by the implementation task.
-- Requires schema review and separate sandbox migration approval. No role grants or historical rewrites.
ALTER TABLE order_schema.return_cases ADD COLUMN approval_notes TEXT;
ALTER TABLE order_schema.return_cases ADD COLUMN rejected_at TIMESTAMP(6) WITHOUT TIME ZONE;
ALTER TABLE order_schema.return_inspections ADD COLUMN customer_reported_at TIMESTAMP(6) WITHOUT TIME ZONE;
