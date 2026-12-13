-- Additive only; not executed by the 21/11 implementation task. No grants/backfill.
ALTER TABLE order_schema.return_inspections ADD COLUMN suggested_disposition VARCHAR(32);
ALTER TABLE order_schema.return_case_items ADD COLUMN restock_policy_version VARCHAR(255);
