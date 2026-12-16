-- Business Activity discovery cho mẫu sản phẩm: null = dùng chung mọi ngành,
-- có mã thì chỉ hiện khi Merchant lọc đúng ngành đó (hoặc không lọc).
ALTER TABLE product_schema.product_templates
    ADD COLUMN IF NOT EXISTS business_activity_code VARCHAR(64);
CREATE INDEX IF NOT EXISTS idx_product_templates_activity
    ON product_schema.product_templates (business_activity_code)
    WHERE status = 'PUBLISHED';
