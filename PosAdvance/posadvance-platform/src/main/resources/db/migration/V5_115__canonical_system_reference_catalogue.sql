-- WP03 R3: restore the original V4.0 reference categories into the current
-- Category module's canonical table, then add generic system reference samples.
-- The original ten IDs are retained because the existing 41 templates reference
-- them. Do not clone tenant data, modify existing canonical rows, or reactivate
-- an inactive category/template. No SKU/barcode, tax rate, selling price or stock.
SET LOCAL lock_timeout = '5s';
LOCK TABLE category_schema.categories, product_schema.product_templates
 IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE wp03_original_category(id text PRIMARY KEY, code text NOT NULL) ON COMMIT DROP;
INSERT INTO wp03_original_category VALUES
 ('10000000-0000-4000-8000-000000000001','FOOD'),
 ('10000000-0000-4000-8000-000000000002','BEVERAGE'),
 ('10000000-0000-4000-8000-000000000003','PERSONAL_CARE'),
 ('10000000-0000-4000-8000-000000000004','HOUSEHOLD'),
 ('10000000-0000-4000-8000-000000000005','STATIONERY'),
 ('10000000-0000-4000-8000-000000000006','ELECTRONICS'),
 ('10000000-0000-4000-8000-000000000007','FASHION'),
 ('10000000-0000-4000-8000-000000000008','BEAUTY'),
 ('10000000-0000-4000-8000-000000000009','BABY'),
 ('10000000-0000-4000-8000-000000000010','OTHER');

DO $$
BEGIN
 IF EXISTS (
    SELECT 1 FROM wp03_original_category s
    LEFT JOIN catalog_schema.product_categories l ON l.category_id=s.id
    WHERE l.category_id IS NULL OR l.code IS DISTINCT FROM s.code
      OR l.scope IS DISTINCT FROM 'SYSTEM' OR l.merchant_id IS NOT NULL OR l.store_id IS NOT NULL
 ) THEN RAISE EXCEPTION 'R3 legacy V4.0 category identity conflict'; END IF;
END $$;

CREATE TEMP TABLE wp03_reference_category(id text PRIMARY KEY,code text NOT NULL,
  name text NOT NULL, activity_code text,sort_order integer NOT NULL,
  status text NOT NULL, created_at timestamp NOT NULL,updated_at timestamp NOT NULL) ON COMMIT DROP;
INSERT INTO wp03_reference_category
 SELECT l.category_id,l.code,l.name,l.activity_code,l.sort_order,l.status,l.created_at,l.updated_at
 FROM catalog_schema.product_categories l JOIN wp03_original_category s ON s.id=l.category_id;
INSERT INTO wp03_reference_category VALUES
 ('10000000-0000-4000-8000-000000000011','CAFE_BEVERAGES','Đồ uống pha chế','FOOD_BEVERAGE',11,'ACTIVE',now(),now()),
 ('10000000-0000-4000-8000-000000000012','PREPARED_FOOD','Món ăn chế biến','FOOD_BEVERAGE',12,'ACTIVE',now(),now()),
 ('10000000-0000-4000-8000-000000000013','FOOD_INGREDIENTS','Nguyên liệu thực phẩm','FOOD_BEVERAGE',13,'ACTIVE',now(),now()),
 ('10000000-0000-4000-8000-000000000014','PACKAGING_SUPPLIES','Bao bì và vật tư đóng gói','RETAIL_SALES',14,'ACTIVE',now(),now());

DO $$
BEGIN
 IF EXISTS (
   SELECT 1 FROM wp03_reference_category s JOIN category_schema.categories c
     ON c.category_id=s.id OR (c.initial_category=true AND lower(c.code)=lower(s.code))
   WHERE c.category_id IS DISTINCT FROM s.id OR c.code IS DISTINCT FROM s.code
     OR c.initial_category IS DISTINCT FROM true
 ) THEN RAISE EXCEPTION 'R3 canonical system category identity conflict'; END IF;
 IF EXISTS (
   SELECT 1 FROM wp03_reference_category c
   WHERE c.activity_code IS NOT NULL AND NOT EXISTS (
      SELECT 1 FROM merchants_schema.business_activities a WHERE a.code=c.activity_code
   )
 ) THEN RAISE EXCEPTION 'R3 category business activity not found'; END IF;
END $$;

INSERT INTO category_schema.categories
 (category_id,code,name,activity_code,sort_order,status,initial_category,created_at,updated_at,version)
SELECT id,code,name,activity_code,sort_order,status,true,created_at,updated_at,0
FROM wp03_reference_category
ON CONFLICT (category_id) DO NOTHING;

CREATE TEMP TABLE wp03_reference_template(id text PRIMARY KEY, code text NOT NULL,
  name text NOT NULL, category_id text NOT NULL) ON COMMIT DROP;
INSERT INTO wp03_reference_template VALUES
 ('20000000-0000-4000-8000-000000000042','CAFE-COFFEE-BLACK','Cà phê đen','10000000-0000-4000-8000-000000000011'),
 ('20000000-0000-4000-8000-000000000043','CAFE-COFFEE-MILK','Cà phê sữa','10000000-0000-4000-8000-000000000011'),
 ('20000000-0000-4000-8000-000000000044','CAFE-TEA-PEACH','Trà đào','10000000-0000-4000-8000-000000000011'),
 ('20000000-0000-4000-8000-000000000045','MEAL-RICE-CHICKEN','Cơm gà','10000000-0000-4000-8000-000000000012'),
 ('20000000-0000-4000-8000-000000000046','MEAL-BREAD-EGG','Bánh mì trứng','10000000-0000-4000-8000-000000000012'),
 ('20000000-0000-4000-8000-000000000047','MEAL-NOODLES-BEEF','Mì bò','10000000-0000-4000-8000-000000000012'),
 ('20000000-0000-4000-8000-000000000048','ING-COFFEE-BEANS','Hạt cà phê rang','10000000-0000-4000-8000-000000000013'),
 ('20000000-0000-4000-8000-000000000049','ING-TEA-LEAVES','Lá trà khô','10000000-0000-4000-8000-000000000013'),
 ('20000000-0000-4000-8000-000000000050','ING-FRESH-MILK','Sữa tươi nguyên liệu','10000000-0000-4000-8000-000000000013'),
 ('20000000-0000-4000-8000-000000000051','PACK-PAPER-CUP','Ly giấy','10000000-0000-4000-8000-000000000014'),
 ('20000000-0000-4000-8000-000000000052','PACK-PAPER-BAG','Túi giấy','10000000-0000-4000-8000-000000000014'),
 ('20000000-0000-4000-8000-000000000053','PACK-FOOD-BOX','Hộp đựng thực phẩm','10000000-0000-4000-8000-000000000014');

DO $$
BEGIN
 IF EXISTS (
    SELECT 1 FROM wp03_reference_template s JOIN product_schema.product_templates t
      ON t.template_id=s.id OR lower(t.template_code)=lower(s.code)
    WHERE t.template_id IS DISTINCT FROM s.id OR t.template_code IS DISTINCT FROM s.code
      OR t.category_id IS DISTINCT FROM s.category_id
 ) THEN RAISE EXCEPTION 'R3 template identity conflict'; END IF;
END $$;

INSERT INTO product_schema.product_templates
 (template_id,template_code,name,category_id,business_activity_code,status,created_at,updated_at)
-- Category.activity_code is a business-activity registry code (e.g. FOOD_BEVERAGE).
-- ProductTemplate.business_activity_code is instead an industry code constrained
-- by V5.104 and validated by V5.107. Do not copy one namespace into the other.
-- Explicit mapping for these reference templates only; packaging is cross-industry.
SELECT s.id,s.code,s.name,s.category_id,
       CASE s.category_id
           WHEN '10000000-0000-4000-8000-000000000011' THEN 'FNB'
           WHEN '10000000-0000-4000-8000-000000000012' THEN 'FNB'
           WHEN '10000000-0000-4000-8000-000000000013' THEN 'FNB'
           ELSE NULL
       END,
       'PUBLISHED',now(),now()
FROM wp03_reference_template s
JOIN category_schema.categories c ON c.category_id=s.category_id
 AND c.initial_category=true AND c.status='ACTIVE'
ON CONFLICT (template_id) DO NOTHING;
-- Existing inactive categories are not reactivated, and no new template is
-- published against one. Report any residual reference gap explicitly.
DO $$
DECLARE unresolved bigint;
BEGIN
 SELECT count(*) INTO unresolved FROM product_schema.product_templates t
 LEFT JOIN category_schema.categories c ON c.category_id=t.category_id
 WHERE t.status='PUBLISHED' AND (c.category_id IS NULL OR c.initial_category IS DISTINCT FROM true);
 IF unresolved>0 THEN RAISE NOTICE 'R3 published templates with unresolved canonical category: %',unresolved; END IF;
END $$;
