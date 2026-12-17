-- Store Selling Policy (ARCH-01B): Store subset của catalog Merchant.
-- Không có dòng = được bán (mặc định), dòng selling_enabled=false = chặn bán tại Store.
CREATE TABLE IF NOT EXISTS catalog_schema.store_product_selling_settings (
    merchant_id UUID NOT NULL,
    store_id UUID NOT NULL,
    merchant_product_id UUID NOT NULL,
    selling_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by_membership_id UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (merchant_id, store_id, merchant_product_id)
);
