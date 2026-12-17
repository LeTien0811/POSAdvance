-- Backfill phân loại ngành cho 41 mẫu sản phẩm seed (V4_0).
-- Mã ngành khớp INDUSTRY_CATEGORIES của setup wizard; null = dùng chung mọi ngành.
-- Chỉ điền khi chưa phân loại, không ghi đè dữ liệu đã chỉnh tay.
UPDATE product_schema.product_templates
SET business_activity_code = CASE
    WHEN template_code LIKE 'FOOD-%' OR template_code LIKE 'BEV-%'
      OR template_code LIKE 'CARE-%' OR template_code LIKE 'HOME-%'
      OR template_code LIKE 'BABY-%' THEN 'RETAIL_GROCERY'
    WHEN template_code LIKE 'STAT-%' THEN 'RETAIL_GENERAL'
    WHEN template_code LIKE 'ELEC-%' THEN 'RETAIL_ELECTRONICS'
    WHEN template_code LIKE 'FASHION-%' OR template_code LIKE 'BEAUTY-%' THEN 'RETAIL_FASHION'
    ELSE NULL
END
WHERE business_activity_code IS NULL
  AND template_code IS NOT NULL;
