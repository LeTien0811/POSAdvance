-- CP-02 (ORD-PKG-02A/02B): Danh mục Đơn vị tính chuẩn (SYSTEM), quy đổi đơn vị bán theo sản phẩm (Merchant),
-- giá bán theo đơn vị quy cách tối thiểu và snapshot quy đổi bất biến trên OrderItem.
-- Forward-only migration: không sửa V5.71, không tự backfill dữ liệu product_kind hoặc unit_code lịch sử.

CREATE TABLE IF NOT EXISTS product_schema.units_of_measure (
    code varchar(32) PRIMARY KEY,
    display_name varchar(120) NOT NULL,
    symbol varchar(24) NOT NULL,
    unit_group varchar(32) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'ACTIVE',
    decimal_precision integer NOT NULL DEFAULT 0,
    allow_fractional boolean NOT NULL DEFAULT false,
    standard_base_code varchar(32) REFERENCES product_schema.units_of_measure(code),
    standard_factor numeric(19, 6),
    version bigint NOT NULL DEFAULT 0,
    created_by varchar(255) NOT NULL DEFAULT 'SYSTEM_SEED',
    updated_by varchar(255) NOT NULL DEFAULT 'SYSTEM_SEED',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_uom_code_format CHECK (code ~ '^[A-Z0-9_]{1,32}$'),
    CONSTRAINT ck_uom_group CHECK (unit_group IN ('COUNT', 'PACKAGING', 'MASS', 'VOLUME', 'LENGTH', 'AREA', 'TIME', 'SERVICE')),
    CONSTRAINT ck_uom_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_uom_precision CHECK (decimal_precision >= 0 AND decimal_precision <= 4),
    CONSTRAINT ck_uom_fractional_precision CHECK (allow_fractional OR decimal_precision = 0),
    CONSTRAINT ck_uom_standard_factor CHECK (
        (standard_base_code IS NULL AND standard_factor IS NULL)
        OR (standard_base_code IS NOT NULL AND standard_factor IS NOT NULL AND standard_factor > 0 AND standard_base_code <> code)
    )
);

CREATE INDEX IF NOT EXISTS idx_uom_group_status
    ON product_schema.units_of_measure (unit_group, status, code);

-- Danh mục seed chuẩn SYSTEM phủ 7 nhóm nghiệp vụ (Số lượng, Đóng gói, Khối lượng, Thể tích, Chiều dài/Diện tích, Thời gian, Dịch vụ).
INSERT INTO product_schema.units_of_measure
    (code, display_name, symbol, unit_group, status, decimal_precision, allow_fractional, standard_base_code, standard_factor, created_by, updated_by)
VALUES
    -- Số lượng (COUNT)
    ('PIECE', 'Cái', 'cái', 'COUNT', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('PAIR', 'Đôi', 'đôi', 'COUNT', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('SET', 'Bộ', 'bộ', 'COUNT', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    -- Đóng gói (PACKAGING)
    ('BOTTLE', 'Chai', 'chai', 'PACKAGING', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('CAN', 'Lon', 'lon', 'PACKAGING', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('PACK', 'Lốc', 'lốc', 'PACKAGING', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('BOX', 'Hộp', 'hộp', 'PACKAGING', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('CARTON', 'Thùng', 'thùng', 'PACKAGING', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('BAG', 'Túi', 'túi', 'PACKAGING', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    -- Khối lượng (MASS)
    ('KG', 'Kilôgam', 'kg', 'MASS', 'ACTIVE', 3, true, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('GRAM', 'Gam', 'g', 'MASS', 'ACTIVE', 0, false, 'KG', 0.001000, 'V5_72_SEED', 'V5_72_SEED'),
    -- Thể tích (VOLUME)
    ('LITER', 'Lít', 'l', 'VOLUME', 'ACTIVE', 3, true, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('ML', 'Mililít', 'ml', 'VOLUME', 'ACTIVE', 0, false, 'LITER', 0.001000, 'V5_72_SEED', 'V5_72_SEED'),
    -- Chiều dài & Diện tích (LENGTH / AREA)
    ('METER', 'Mét', 'm', 'LENGTH', 'ACTIVE', 2, true, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('CM', 'Centimét', 'cm', 'LENGTH', 'ACTIVE', 0, false, 'METER', 0.010000, 'V5_72_SEED', 'V5_72_SEED'),
    ('SQM', 'Mét vuông', 'm²', 'AREA', 'ACTIVE', 2, true, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    -- Thời gian (TIME)
    ('HOUR', 'Giờ', 'giờ', 'TIME', 'ACTIVE', 2, true, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('MINUTE', 'Phút', 'phút', 'TIME', 'ACTIVE', 0, false, 'HOUR', 0.016667, 'V5_72_SEED', 'V5_72_SEED'),
    ('DAY', 'Ngày', 'ngày', 'TIME', 'ACTIVE', 1, true, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    -- Đơn vị dịch vụ (SERVICE)
    ('SESSION', 'Buổi', 'buổi', 'SERVICE', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('VISIT', 'Lượt', 'lượt', 'SERVICE', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED'),
    ('PACKAGE_SVC', 'Gói dịch vụ', 'gói', 'SERVICE', 'ACTIVE', 0, false, NULL, NULL, 'V5_72_SEED', 'V5_72_SEED')
ON CONFLICT (code) DO NOTHING;

-- Cấu hình quy đổi đơn vị bán -> đơn vị cơ sở riêng theo từng Product của Merchant.
CREATE TABLE IF NOT EXISTS product_schema.product_unit_conversions (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    product_id varchar(255) NOT NULL REFERENCES product_schema.products(product_id),
    selling_unit_code varchar(32) NOT NULL REFERENCES product_schema.units_of_measure(code),
    base_unit_code varchar(32) NOT NULL,
    conversion_factor numeric(19, 6) NOT NULL,
    conversion_source varchar(32) NOT NULL DEFAULT 'MERCHANT_PACKAGING',
    status varchar(16) NOT NULL DEFAULT 'ACTIVE',
    version bigint NOT NULL DEFAULT 0,
    created_by varchar(255) NOT NULL,
    updated_by varchar(255) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_product_unit_conv UNIQUE (merchant_id, product_id, selling_unit_code),
    CONSTRAINT ck_puc_factor_positive CHECK (conversion_factor > 0 AND conversion_factor <= 1000000),
    CONSTRAINT ck_puc_diff_unit CHECK (upper(selling_unit_code) <> upper(base_unit_code)),
    CONSTRAINT ck_puc_source CHECK (conversion_source IN ('SYSTEM_STANDARD', 'MERCHANT_PACKAGING')),
    CONSTRAINT ck_puc_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX IF NOT EXISTS idx_puc_merchant_product
    ON product_schema.product_unit_conversions (merchant_id, product_id, status);

-- Giá bán tường minh cho đơn vị quy cách khác đơn vị cơ sở (không tự nhân giá cơ sở).
CREATE TABLE IF NOT EXISTS catalog_schema.product_selling_unit_prices (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    product_id varchar(255) NOT NULL,
    selling_unit_code varchar(32) NOT NULL REFERENCES product_schema.units_of_measure(code),
    sale_price numeric(19, 4) NOT NULL CHECK (sale_price > 0),
    currency_code varchar(3) NOT NULL DEFAULT 'VND',
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    updated_by varchar(255) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_product_selling_unit_price
    ON catalog_schema.product_selling_unit_prices (merchant_id, COALESCE(store_id, ''), product_id, selling_unit_code);

CREATE INDEX IF NOT EXISTS idx_psup_merchant_product
    ON catalog_schema.product_selling_unit_prices (merchant_id, product_id, status);

-- Snapshot quy đổi đơn vị bất biến trên order_schema.order_items (nullable cho đơn lịch sử).
ALTER TABLE order_schema.order_items
    ADD COLUMN IF NOT EXISTS selling_unit varchar(32),
    ADD COLUMN IF NOT EXISTS selling_quantity numeric(19, 4),
    ADD COLUMN IF NOT EXISTS conversion_factor numeric(19, 6),
    ADD COLUMN IF NOT EXISTS base_quantity numeric(19, 4),
    ADD COLUMN IF NOT EXISTS unit_conversion_id uuid,
    ADD COLUMN IF NOT EXISTS unit_conversion_version bigint;

-- Quyền quản trị danh mục đơn vị tính chuẩn cấp SYSTEM (không cấp cho Merchant).
INSERT INTO authorization_schema.permissions
    (permission_id, code, resource, action, service_code, status, permission_scope, description, created_at, updated_at)
VALUES
    ('cp02-system-unit-management', 'SYSTEM_UNIT_MANAGEMENT', 'UNIT_OF_MEASURE', 'MANAGEMENT',
     'POSADVANCE', 'ACTIVE', 'SYSTEM', 'Quản trị danh mục đơn vị tính chuẩn cấp hệ thống', now(), now())
ON CONFLICT (code) DO UPDATE
SET permission_scope = 'SYSTEM',
    status = 'ACTIVE',
    updated_at = now();

INSERT INTO authorization_schema.role_permissions_assignment
    (role_permission_id, role_id, permission_id, active, created_by, created_at)
SELECT
    'cp02-' || r.code || '-SYSTEM_UNIT_MANAGEMENT',
    r.role_id,
    p.permission_id,
    true,
    'V5_72__canonical_uom',
    now()
FROM authorization_schema.business_roles r
JOIN authorization_schema.permissions p ON p.code = 'SYSTEM_UNIT_MANAGEMENT'
WHERE r.merchant_id IS NULL
  AND r.owner_id IS NULL
  AND r.is_system_role = true
  AND r.owner_scope = 'SYSTEM'
  AND r.code = 'SYSTEM_ADMIN'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- Bảo đảm bảng dùng chung category_schema.merchant_categories_assignment có default UUID cho cả 2 cột ID
-- khi Hibernate chèn qua ProductCategoryAssignment hoặc MerchantCategoryAssignment trong luồng tạo Product nguyên tử.
ALTER TABLE category_schema.merchant_categories_assignment
    ALTER COLUMN merchant_categories_assignment_id SET DEFAULT gen_random_uuid()::text,
    ALTER COLUMN product_categories_assignment_id SET DEFAULT gen_random_uuid()::text;
