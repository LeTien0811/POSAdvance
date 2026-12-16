-- ORD-PKG-02: Tách product_kind (GOODS / SERVICE) độc lập với track_inventory và phân loại kế toán.
-- Không backfill dữ liệu lịch sử chưa xác định; giá trị NULL được bảo toàn cho dữ liệu cũ.

ALTER TABLE product_schema.products
    ADD COLUMN IF NOT EXISTS product_kind varchar(16);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'chk_products_product_kind'
          AND connamespace = 'product_schema'::regnamespace
    ) THEN
        ALTER TABLE product_schema.products
            ADD CONSTRAINT chk_products_product_kind
            CHECK (product_kind IS NULL OR product_kind IN ('GOODS', 'SERVICE'));
    END IF;
END $$;

ALTER TABLE product_schema.product_configuration_snapshot
    ADD COLUMN IF NOT EXISTS product_kind varchar(16);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'chk_product_cfg_snapshot_product_kind'
          AND connamespace = 'product_schema'::regnamespace
    ) THEN
        ALTER TABLE product_schema.product_configuration_snapshot
            ADD CONSTRAINT chk_product_cfg_snapshot_product_kind
            CHECK (product_kind IS NULL OR product_kind IN ('GOODS', 'SERVICE'));
    END IF;
END $$;

ALTER TABLE order_schema.order_items
    ADD COLUMN IF NOT EXISTS product_kind varchar(16);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'chk_order_items_product_kind'
          AND connamespace = 'order_schema'::regnamespace
    ) THEN
        ALTER TABLE order_schema.order_items
            ADD CONSTRAINT chk_order_items_product_kind
            CHECK (product_kind IS NULL OR product_kind IN ('GOODS', 'SERVICE'));
    END IF;
END $$;
