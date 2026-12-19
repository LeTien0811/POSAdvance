-- Dot 3B Commit 2a: index cho ProductCatalogQueryApi (POS scan,
-- catalog Diem, dependency counters) va EXISTS giao dich
-- inventory/order (muc 5.1-5.3 ke hoach). Chi them index, khong doi
-- du lieu/rang buoc; IF NOT EXISTS de chay lai an toan tren DB da co
-- index tuong duong tu dot truoc.

-- POS scan fallback SKU theo Merchant (barcode da co
-- idx_puc_merchant_barcode o V5_143).
CREATE INDEX IF NOT EXISTS idx_mpa_merchant_lower_sku
    ON product_schema.merchant_product_assignment (merchant_id, lower(sku))
    WHERE sku IS NOT NULL;

-- Dependency don vi SYSTEM: Product ACTIVE theo base_uom_code gom ca
-- mau initial_product=true va san pham Merchant; dong quy doi ACTIVE
-- theo selling/base code.
CREATE INDEX IF NOT EXISTS idx_products_active_base_uom
    ON product_schema.products (upper(base_uom_code))
    WHERE status = 'ACTIVE' AND base_uom_code IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_puc_active_selling_unit
    ON product_schema.product_unit_conversions (upper(selling_unit_code))
    WHERE status = 'ACTIVE';
CREATE INDEX IF NOT EXISTS idx_puc_active_base_unit
    ON product_schema.product_unit_conversions (upper(base_unit_code))
    WHERE status = 'ACTIVE';

-- Dependency VAT SYSTEM: Product ACTIVE theo vat_classification_code
-- (legacy vat_classification giu toi commit don).
CREATE INDEX IF NOT EXISTS idx_products_active_vat_code
    ON product_schema.products (upper(vat_classification_code))
    WHERE status = 'ACTIVE' AND vat_classification_code IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_products_active_vat_legacy
    ON product_schema.products (upper(vat_classification))
    WHERE status = 'ACTIVE' AND vat_classification IS NOT NULL;

-- Catalog Diem loc store setting truoc phan trang + sap display_order.
CREATE INDEX IF NOT EXISTS idx_store_setting_merchant_store_display
    ON catalog_schema.store_product_selling_settings
        (merchant_id, store_id, display_order, product_id);

-- EXISTS giao dich order: product + don vi ban, pham vi Merchant qua
-- orders; tham chieu conversion theo lo.
CREATE INDEX IF NOT EXISTS idx_order_items_product_selling_unit
    ON order_schema.order_items (merchant_product_id, upper(selling_unit));
CREATE INDEX IF NOT EXISTS idx_orders_merchant_id
    ON order_schema.orders (merchant_id, id);
CREATE INDEX IF NOT EXISTS idx_order_items_unit_conversion
    ON order_schema.order_items (unit_conversion_id)
    WHERE unit_conversion_id IS NOT NULL;

-- EXISTS giao dich inventory theo Merchant + Product.
CREATE INDEX IF NOT EXISTS idx_inventory_movements_merchant_product
    ON catalog_schema.inventory_movements (merchant_id, merchant_product_id);
CREATE INDEX IF NOT EXISTS idx_inventory_balances_merchant_product
    ON catalog_schema.inventory_balances (merchant_id, merchant_product_id);
