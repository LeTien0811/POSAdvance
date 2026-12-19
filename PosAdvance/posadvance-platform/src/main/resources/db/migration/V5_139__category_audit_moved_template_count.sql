-- Phase 1 Category: audit thay the danh muc he thong ghi them so mau
-- san pham da chuyen (moved_template_count) ben canh moved_product_count
-- da co tu V5_137. Additive, nullable: dong audit cu giu NULL, khong
-- backfill suy dien. So migration trong tiep theo da re-verify tren
-- nhanh muse/system-roles-catalogue @ d0ee3fa (max V5_138).
ALTER TABLE category_schema.category_change_audit
    ADD COLUMN IF NOT EXISTS moved_template_count integer;
