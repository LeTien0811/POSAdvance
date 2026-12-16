-- ARCH-01A: catalogue capability thay enum đóng ở tầng ứng dụng.
-- Giữ nguyên dữ liệu selection/configuration/audit hiện hữu (V5_52/V5_53):
-- chỉ nới độ dài mã, bỏ CHECK đóng, thêm FK về catalogue sau khi seed.
-- V5_74 dành riêng cho Business Activity của Owner, không dùng tại đây.

CREATE TABLE group_schema.capability_definition (
    code varchar(64) PRIMARY KEY,
    display_name varchar(255) NOT NULL,
    description varchar(1000),
    active boolean NOT NULL DEFAULT true,
    sort_order integer NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz,
    CONSTRAINT ck_capability_definition_code CHECK (code ~ '^[A-Z][A-Z0-9_]{1,63}$')
);

INSERT INTO group_schema.capability_definition (code, display_name, description, active, sort_order)
VALUES
    ('FINANCE', 'Thu chi', 'Tài khoản tiền, dòng tiền và đối soát', true, 10),
    ('SALES', 'Bán hàng', 'POS, đơn hàng và điểm kinh doanh', true, 20),
    ('INVENTORY', 'Kho hàng', 'Tồn kho, nhập xuất và điều chuyển', true, 30)
ON CONFLICT (code) DO NOTHING;

ALTER TABLE group_schema.capability_selection
    ALTER COLUMN capability TYPE varchar(64);
ALTER TABLE group_schema.capability_configuration
    ALTER COLUMN capability TYPE varchar(64);
ALTER TABLE group_schema.capability_selection_audit
    ALTER COLUMN capability TYPE varchar(64);
ALTER TABLE group_schema.capability_configuration_audit
    ALTER COLUMN capability TYPE varchar(64);

-- Bỏ CHECK đóng capability IN (...) của V5_52/V5_53 (tên constraint do
-- PostgreSQL tự sinh), thay bằng FK về catalogue để thêm capability mới
-- không cần migration sửa CHECK.
DO $$
DECLARE
    constraint_row record;
BEGIN
    FOR constraint_row IN
        SELECT conname, conrelid::regclass AS table_name
        FROM pg_constraint
        WHERE contype = 'c'
          AND conrelid IN (
              'group_schema.capability_selection'::regclass,
              'group_schema.capability_configuration'::regclass)
          AND pg_get_constraintdef(oid) LIKE '%capability%'
    LOOP
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I',
                       constraint_row.table_name, constraint_row.conname);
    END LOOP;
END $$;

ALTER TABLE group_schema.capability_selection
    ADD CONSTRAINT fk_capability_selection_definition
    FOREIGN KEY (capability) REFERENCES group_schema.capability_definition (code);
ALTER TABLE group_schema.capability_configuration
    ADD CONSTRAINT fk_capability_configuration_definition
    FOREIGN KEY (capability) REFERENCES group_schema.capability_definition (code);
