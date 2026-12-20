-- Dot 6 6A-6c: xuat kho + kiem ke theo snapshot don vi/lo, kiem ke duyet 1 cap.
-- Additive: dong lich su giu NULL, khong suy dien he so/lo.
ALTER TABLE catalog_schema.stock_issue_items
    ADD COLUMN IF NOT EXISTS lot_code varchar(64);
ALTER TABLE catalog_schema.stock_take_adjustment_items
    ADD COLUMN IF NOT EXISTS lot_code varchar(64);
ALTER TABLE catalog_schema.stock_take_adjustments
    ADD COLUMN IF NOT EXISTS approved_by_membership_id varchar(255);
ALTER TABLE catalog_schema.stock_take_adjustments
    ADD COLUMN IF NOT EXISTS approved_at timestamp;

DO $$
DECLARE draft_issue_without_snapshot bigint;
DECLARE draft_take_without_snapshot bigint;
BEGIN
    SELECT count(*) INTO draft_issue_without_snapshot
    FROM catalog_schema.stock_issue_items i
    JOIN catalog_schema.stock_issue_vouchers v ON v.voucher_id = i.voucher_id
    WHERE v.status = 'DRAFT' AND i.unit_code IS NULL;
    SELECT count(*) INTO draft_take_without_snapshot
    FROM catalog_schema.stock_take_adjustment_items i
    JOIN catalog_schema.stock_take_adjustments a ON a.adjustment_id = i.adjustment_id
    WHERE a.status IN ('DRAFT', 'APPROVED') AND i.unit_code IS NULL;
    RAISE NOTICE 'V5_156 draft issue items without unit snapshot: % (post fail-closed ISSUE_SNAPSHOT_MISSING)',
        draft_issue_without_snapshot;
    RAISE NOTICE 'V5_156 draft/approved stock-take items without unit snapshot: % (post fail-closed STOCK_TAKE_SNAPSHOT_MISSING)',
        draft_take_without_snapshot;
END $$;
