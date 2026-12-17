-- WP-04 / DEC-GRAD-08: ghi nhận quan hệ template -> Product đã adopt,
-- chống adopt trùng cho cùng một Merchant kể cả khi retry/đồng thời.
-- Lưu ý kiểu dữ liệu: hệ thống dùng varchar(255) cho mọi ID
-- (product_templates.template_id, products.product_id, merchant_id),
-- không dùng uuid, nên bảng này theo cùng quy ước để FK tương thích.
-- FK merchant_id không khai vì bảng Merchant thuộc schema khác và chưa
-- xác minh tên bảng/khóa tại thời điểm viết migration này.
CREATE TABLE IF NOT EXISTS product_schema.product_template_adoptions (
    id varchar(255) NOT NULL,
    merchant_id varchar(255) NOT NULL,
    template_id varchar(255) NOT NULL,
    product_id varchar(255) NOT NULL,
    created_at timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_pta_merchant_template UNIQUE (merchant_id, template_id),
    CONSTRAINT fk_pta_template FOREIGN KEY (template_id)
        REFERENCES product_schema.product_templates (template_id),
    CONSTRAINT fk_pta_product FOREIGN KEY (product_id)
        REFERENCES product_schema.products (product_id)
);
