-- Dot 6 6A-7: chot ngay kho tinh lai movement sau nhap tai POST + dong
-- dau khoang da chot + doi soat movement/ton tong/ton lo.
-- Additive: ban chot lich su giu NULL o cot dong dau/doi soat, khong suy
-- dien so cu thanh so doi soat.
ALTER TABLE catalog_schema.stock_daily_closes
    ADD COLUMN IF NOT EXISTS movement_window_start_at timestamp;
ALTER TABLE catalog_schema.stock_daily_closes
    ADD COLUMN IF NOT EXISTS movement_window_end_at timestamp;
ALTER TABLE catalog_schema.stock_daily_closes
    ADD COLUMN IF NOT EXISTS total_in_quantity numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE catalog_schema.stock_daily_closes
    ADD COLUMN IF NOT EXISTS total_out_quantity numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE catalog_schema.stock_daily_closes
    ADD COLUMN IF NOT EXISTS net_quantity_delta numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE catalog_schema.stock_daily_closes
    ADD COLUMN IF NOT EXISTS discrepancy_product_count integer NOT NULL DEFAULT 0;

ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS total_returned_qty numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS total_in_qty numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS total_out_qty numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS net_delta_qty numeric(19,4) NOT NULL DEFAULT 0;
ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS closing_on_hand_qty numeric(19,4);
ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS lot_on_hand_qty numeric(19,4);
ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS balance_discrepancy_qty numeric(19,4);
ALTER TABLE catalog_schema.stock_daily_close_items
    ADD COLUMN IF NOT EXISTS lot_discrepancy_qty numeric(19,4);

DO $$
DECLARE draft_without_window bigint;
DECLARE posted_without_window bigint;
BEGIN
    SELECT count(*) INTO draft_without_window
    FROM catalog_schema.stock_daily_closes
    WHERE status = 'DRAFT' AND movement_window_start_at IS NULL;
    SELECT count(*) INTO posted_without_window
    FROM catalog_schema.stock_daily_closes
    WHERE status = 'POSTED' AND movement_window_start_at IS NULL;
    RAISE NOTICE 'V5_157 draft daily closes without movement window stamp: % (recomputed at POST)', draft_without_window;
    RAISE NOTICE 'V5_157 posted legacy daily closes without window/reconciliation: % (kept as-is, not backfilled)', posted_without_window;
END $$;
