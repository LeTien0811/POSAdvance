-- Sửa khóa chính bảng merchants_schema.store_business_activities từ (store_id)
-- sang khóa chính tổ hợp (store_id, activities_id) để khớp với entity StoreBusinessActivities (@IdClass)
-- và cho phép một cửa hàng có nhiều ngành nghề kinh doanh khi chạy Setup Wizard.
-- Bảo toàn toàn bộ dữ liệu hiện hữu và giữ nguyên ràng buộc UNIQUE (store_id, activities_id).

DO $$
DECLARE
    pk_name text;
    pk_cols text;
BEGIN
    SELECT c.conname,
           string_agg(a.attname, ',' ORDER BY u.ord)
      INTO pk_name, pk_cols
      FROM pg_constraint c
      JOIN LATERAL unnest(c.conkey) WITH ORDINALITY AS u(attnum, ord) ON true
      JOIN pg_attribute a
        ON a.attrelid = c.conrelid
       AND a.attnum = u.attnum
     WHERE c.conrelid = 'merchants_schema.store_business_activities'::regclass
       AND c.contype = 'p'
     GROUP BY c.conname;

    IF pk_cols IS DISTINCT FROM 'store_id,activities_id' THEN
        IF pk_name IS NOT NULL THEN
            EXECUTE format(
                'ALTER TABLE merchants_schema.store_business_activities DROP CONSTRAINT %I',
                pk_name
            );
        END IF;

        ALTER TABLE merchants_schema.store_business_activities
            ADD CONSTRAINT store_business_activities_pkey PRIMARY KEY (store_id, activities_id);
    END IF;
END $$;
