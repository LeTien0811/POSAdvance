-- Dot 6 6A-5a: snapshot don vi ban/co so + phan bo lo cho tra hang.
-- Additive: dong cu giu NULL, khong suy dien he so/lo/COGS lich su.
ALTER TABLE order_schema.return_case_items
    ADD COLUMN IF NOT EXISTS sold_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS conversion_rate numeric(19,6),
    ADD COLUMN IF NOT EXISTS base_unit_code varchar(32),
    ADD COLUMN IF NOT EXISTS requested_base_qty numeric(19,4),
    ADD COLUMN IF NOT EXISTS received_base_qty numeric(19,4),
    ADD COLUMN IF NOT EXISTS cost_evidence_status varchar(32);
ALTER TABLE order_schema.return_case_items
    ALTER COLUMN unit_cost DROP NOT NULL;
ALTER TABLE order_schema.return_case_items
    DROP CONSTRAINT IF EXISTS ck_return_case_items_unit_snapshot;
ALTER TABLE order_schema.return_case_items
    ADD CONSTRAINT ck_return_case_items_unit_snapshot CHECK (
        (sold_unit_code IS NULL AND conversion_rate IS NULL AND base_unit_code IS NULL
            AND requested_base_qty IS NULL AND received_base_qty IS NULL)
        OR
        (sold_unit_code IS NOT NULL AND conversion_rate IS NOT NULL AND conversion_rate >= 1
            AND base_unit_code IS NOT NULL AND requested_base_qty IS NOT NULL
            AND requested_base_qty > 0
            AND (received_base_qty IS NULL OR received_base_qty >= 0))
    );
CREATE TABLE IF NOT EXISTS order_schema.return_case_item_lot_allocations (
    id uuid PRIMARY KEY,
    return_case_item_id uuid NOT NULL REFERENCES order_schema.return_case_items(id),
    lot_id varchar(255) NOT NULL,
    base_quantity numeric(19,4) NOT NULL CHECK (base_quantity > 0),
    unit_cost numeric(19,4),
    created_at timestamp NOT NULL DEFAULT now(),
    CONSTRAINT uk_return_item_lot UNIQUE (return_case_item_id, lot_id)
);
CREATE INDEX IF NOT EXISTS idx_return_item_lot_item
    ON order_schema.return_case_item_lot_allocations(return_case_item_id);
ALTER TABLE order_schema.return_cases
    ADD COLUMN IF NOT EXISTS client_request_id varchar(128),
    ADD COLUMN IF NOT EXISTS request_payload_hash varchar(64);
CREATE UNIQUE INDEX IF NOT EXISTS uk_return_cases_client_request
    ON order_schema.return_cases(merchant_id, store_id, requested_by, client_request_id)
    WHERE client_request_id IS NOT NULL;
ALTER TABLE order_schema.orders
    ADD COLUMN IF NOT EXISTS cancelled_by_membership_id varchar(255),
    ADD COLUMN IF NOT EXISTS cancelled_at timestamp,
    ADD COLUMN IF NOT EXISTS cancellation_reason text;
DO $$
DECLARE legacy_items bigint;
BEGIN
    SELECT count(*) INTO legacy_items FROM order_schema.return_case_items
     WHERE sold_unit_code IS NULL;
    RAISE NOTICE 'V5_152 legacy return_case_items without unit snapshot: %', legacy_items;
END $$;
