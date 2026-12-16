-- Product Type (ARCH-01B): danh sach co dinh loai tai san ke toan, doc lap
-- GOODS/SERVICE. Cot tren merchant_products (bang that o product_schema sau
-- V5_7; catalog_schema la compatibility view) va products (bang JPA chinh
-- cua Product) de create/update/adopt ghi cung mot gia tri.
-- NULL = san pham lich su chua phan loai, khong suy dien mac dinh.
ALTER TABLE product_schema.merchant_products
    ADD COLUMN IF NOT EXISTS product_type character varying(32);
ALTER TABLE product_schema.products
    ADD COLUMN IF NOT EXISTS product_type character varying(32);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_merchant_products_product_type') THEN
        ALTER TABLE product_schema.merchant_products
            ADD CONSTRAINT ck_merchant_products_product_type
            CHECK (product_type IS NULL OR product_type IN
                ('MERCHANDISE','RAW_MATERIAL','TOOL_SUPPLY','FINISHED_GOODS','SERVICE','OTHER'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_products_product_type') THEN
        ALTER TABLE product_schema.products
            ADD CONSTRAINT ck_products_product_type
            CHECK (product_type IS NULL OR product_type IN
                ('MERCHANDISE','RAW_MATERIAL','TOOL_SUPPLY','FINISHED_GOODS','SERVICE','OTHER'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_merchant_products_product_type
    ON product_schema.merchant_products (merchant_id, product_type);

-- View SELECT * phai tao lai de lo cot moi cho native SQL cu.
CREATE OR REPLACE VIEW catalog_schema.merchant_products AS
    SELECT * FROM product_schema.merchant_products;
