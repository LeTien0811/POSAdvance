-- 6A-6a: phieu nhap ghi lo + snapshot don vi giao dich.
-- Additive: thong tin lo khai tren dong phieu nhap (snapshot don vi da co
-- tu V5_149); nang precision stock_lots dong bo LotBalance/InventoryBalance
-- (ton du precision ghi nhan o 6A-1a, trinh o 6A-6).
ALTER TABLE catalog_schema.stock_receipt_items
    ADD COLUMN lot_code varchar(64),
    ADD COLUMN manufactured_at timestamp,
    ADD COLUMN expiry_at timestamp;

CREATE INDEX idx_v5154_receipt_item_lot_code
    ON catalog_schema.stock_receipt_items (merchant_product_id, lot_code);

ALTER TABLE catalog_schema.stock_lots
    ALTER COLUMN initial_qty TYPE numeric(19,4),
    ALTER COLUMN unit_cost TYPE numeric(19,4);

DO $$
DECLARE draft_without_snapshot bigint;
BEGIN
    SELECT count(*) INTO draft_without_snapshot
    FROM catalog_schema.stock_receipt_items i
    JOIN catalog_schema.stock_receipts r ON r.receipt_id = i.receipt_id
    WHERE r.status = 'DRAFT' AND i.unit_code IS NULL;
    RAISE NOTICE 'V5_154 draft receipt items without unit snapshot: % (post se fail-closed RECEIPT_SNAPSHOT_MISSING, huy va nhap lai)',
        draft_without_snapshot;
END $$;
