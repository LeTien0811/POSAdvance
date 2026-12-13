-- =====================================================================================
-- POSADVANCE PLATFORM — MIGRATION V5_5
-- Script: V5_5__order_legacy_item_type_and_integrity.sql
-- Description: Correct item_type classification for legacy OrderItems, drop misleading default,
--              add integrity check constraints for CATALOG vs LEGACY items.
-- Pattern: Zero-downtime Expand-Contract. Non-destructive.
-- =====================================================================================

-- 1. DROP DEFAULT 'CATALOG' TRÊN CỘT ITEM_TYPE ĐỂ TRÁNH GÁN SAI CHO DỮ LIỆU CŨ HOẶC INSERT THIẾU THÔNG TIN
ALTER TABLE order_schema.order_items ALTER COLUMN item_type DROP DEFAULT;

-- BỔ SUNG CỘT PAYMENT_REFERENCE TRÊN BẢNG ORDERS ĐỂ TRUY VẾT MÃ THAM CHIẾU GIAO DỊCH VÀ CHỐNG TRÙNG LẶP
ALTER TABLE order_schema.orders ADD COLUMN IF NOT EXISTS payment_reference character varying(255);

-- 2. CẬP NHẬT CÁC BẢN GHI LỊCH SỬ CHƯA ĐƯỢC ÁNH XẠ HOẶC THIẾU MERCHANT_PRODUCT_ID SANG 'LEGACY'
-- Chỉ các bản ghi có merchant_product_id hợp lệ và identity_resolution_status = 'VERIFIED_CATALOG_MAPPING'
-- mới được coi là CATALOG. Mọi bản ghi khác được bảo tồn dưới dạng LEGACY.
UPDATE order_schema.order_items
SET item_type = 'LEGACY'
WHERE item_type = 'CATALOG'
  AND (merchant_product_id IS NULL OR trim(merchant_product_id) = '' OR identity_resolution_status <> 'VERIFIED_CATALOG_MAPPING');

-- 3. BỔ SUNG CHECK CONSTRAINT ĐẢM BẢO TÍNH TOÀN VẸN CỦA ITEM_TYPE
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_order_items_item_type'
    ) THEN
        ALTER TABLE order_schema.order_items
            ADD CONSTRAINT chk_order_items_item_type
            CHECK (item_type IN ('CATALOG', 'LEGACY', 'MANUAL'));
    END IF;
END $$;

-- 4. BỔ SUNG CHECK CONSTRAINT: NẾU LÀ CATALOG BẮT BUỘC PHẢI CÓ MERCHANT_PRODUCT_ID
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_order_items_catalog_merchant_product'
    ) THEN
        ALTER TABLE order_schema.order_items
            ADD CONSTRAINT chk_order_items_catalog_merchant_product
            CHECK (item_type <> 'CATALOG' OR (merchant_product_id IS NOT NULL AND trim(merchant_product_id) <> ''));
    END IF;
END $$;

-- 5. BÌNH LUẬN TÀI LIỆU HÓA RÀNG BUỘC
COMMENT ON COLUMN order_schema.order_items.item_type IS
    'Phân loại mặt hàng: CATALOG (sản phẩm Catalog Monolith có merchant_product_id), LEGACY (dữ liệu lịch sử từ microservice), MANUAL (tạm khóa)';
