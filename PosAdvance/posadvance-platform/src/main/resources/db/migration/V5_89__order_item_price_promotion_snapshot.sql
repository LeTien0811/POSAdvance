-- Snapshot giá/khuyến mãi tại checkout lên dòng đơn (DEC-V2-08).
-- Additive, nullable: đơn cũ giữ NULL (không suy diễn giảm giá lịch sử).
ALTER TABLE order_schema.order_items
    ADD COLUMN IF NOT EXISTS base_unit_price NUMERIC(19,4),
    ADD COLUMN IF NOT EXISTS line_discount_total NUMERIC(19,4),
    ADD COLUMN IF NOT EXISTS promotion_snapshot TEXT;
