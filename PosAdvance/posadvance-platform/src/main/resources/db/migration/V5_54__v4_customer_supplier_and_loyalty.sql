-- Dữ liệu nghiệp vụ V4 mới. Các bảng do Hibernate tạo trước cần đối chiếu riêng.
CREATE SCHEMA IF NOT EXISTS customer_schema;
CREATE SCHEMA IF NOT EXISTS supplier_schema;
CREATE SCHEMA IF NOT EXISTS loyalty_schema;

CREATE TABLE customer_schema.customer_profiles (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    name varchar(255) NOT NULL,
    normalized_name varchar(255) NOT NULL,
    phone varchar(255) NOT NULL,
    normalized_phone varchar(255) NOT NULL,
    follow_up_due_date date,
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_customer_merchant_name_phone UNIQUE (merchant_id, normalized_name, normalized_phone),
    CONSTRAINT uq_customer_merchant_id UNIQUE (merchant_id, id)
);
CREATE INDEX idx_customer_merchant_phone ON customer_schema.customer_profiles (merchant_id, normalized_phone);

CREATE TABLE supplier_schema.supplier_profiles (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    name varchar(255) NOT NULL,
    phone varchar(255),
    tax_code varchar(255),
    status varchar(255) NOT NULL,
    created_at timestamptz NOT NULL
);
CREATE INDEX idx_supplier_merchant_name ON supplier_schema.supplier_profiles (merchant_id, name);

CREATE TABLE loyalty_schema.loyalty_ledger_entries (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    customer_id uuid NOT NULL,
    source_key varchar(255) NOT NULL,
    entry_type varchar(255) NOT NULL,
    points bigint NOT NULL,
    fair_value_per_point numeric(19,4),
    expires_at timestamptz,
    reason varchar(255),
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_loyalty_source_type UNIQUE (merchant_id, source_key, entry_type),
    CONSTRAINT fk_loyalty_customer_scope FOREIGN KEY (merchant_id, customer_id)
        REFERENCES customer_schema.customer_profiles (merchant_id, id)
);
CREATE INDEX idx_loyalty_merchant_customer ON loyalty_schema.loyalty_ledger_entries (merchant_id, customer_id);
