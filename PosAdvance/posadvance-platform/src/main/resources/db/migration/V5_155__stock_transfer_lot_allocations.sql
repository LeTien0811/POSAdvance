-- Dot 6 6A-6b: dieu chuyen 2 buoc theo snapshot don vi + phan bo lo.
-- Additive: dong lich su giu NULL, khong suy dien he so/lo.
ALTER TABLE catalog_schema.stock_transfer_items
    ADD COLUMN IF NOT EXISTS lot_code varchar(64);

CREATE TABLE IF NOT EXISTS catalog_schema.stock_transfer_item_lot_allocations (
    id uuid PRIMARY KEY,
    transfer_item_id varchar(255) NOT NULL
        REFERENCES catalog_schema.stock_transfer_items(transfer_item_id),
    sequence_no integer NOT NULL CHECK (sequence_no > 0),
    source_lot_id varchar(255),
    source_lot_code varchar(64),
    destination_lot_id varchar(255),
    destination_lot_code varchar(64),
    base_quantity numeric(19,4) NOT NULL CHECK (base_quantity > 0),
    received_quantity numeric(19,4) NOT NULL DEFAULT 0 CHECK (received_quantity >= 0),
    returned_quantity numeric(19,4) NOT NULL DEFAULT 0 CHECK (returned_quantity >= 0),
    unit_cost numeric(19,4) NOT NULL CHECK (unit_cost >= 0),
    picking_policy varchar(16),
    created_at timestamp NOT NULL DEFAULT now(),
    updated_at timestamp,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_transfer_item_lot_seq UNIQUE (transfer_item_id, sequence_no),
    CONSTRAINT uk_transfer_item_source_lot UNIQUE (transfer_item_id, source_lot_id),
    CONSTRAINT ck_transfer_allocation_progress
        CHECK (received_quantity + returned_quantity <= base_quantity)
);

CREATE INDEX IF NOT EXISTS idx_transfer_item_lot_item
    ON catalog_schema.stock_transfer_item_lot_allocations(transfer_item_id);
CREATE INDEX IF NOT EXISTS idx_transfer_item_lot_source
    ON catalog_schema.stock_transfer_item_lot_allocations(source_lot_id);
CREATE INDEX IF NOT EXISTS idx_transfer_item_lot_destination
    ON catalog_schema.stock_transfer_item_lot_allocations(destination_lot_id);

DO $$
DECLARE draft_without_snapshot bigint;
DECLARE in_transit_without_snapshot bigint;
BEGIN
    SELECT count(*) INTO draft_without_snapshot
    FROM catalog_schema.stock_transfer_items i
    JOIN catalog_schema.stock_transfers t ON t.transfer_id = i.transfer_id
    WHERE t.status = 'DRAFT' AND i.unit_code IS NULL;
    SELECT count(*) INTO in_transit_without_snapshot
    FROM catalog_schema.stock_transfer_items i
    JOIN catalog_schema.stock_transfers t ON t.transfer_id = i.transfer_id
    WHERE t.status = 'IN_TRANSIT' AND i.unit_code IS NULL;
    RAISE NOTICE 'V5_155 draft transfer items without unit snapshot: % (dispatch fail-closed TRANSFER_SNAPSHOT_MISSING)',
        draft_without_snapshot;
    RAISE NOTICE 'V5_155 in-transit legacy transfer items without unit snapshot: % (receive/cancel full legacy path)',
        in_transit_without_snapshot;
END $$;
