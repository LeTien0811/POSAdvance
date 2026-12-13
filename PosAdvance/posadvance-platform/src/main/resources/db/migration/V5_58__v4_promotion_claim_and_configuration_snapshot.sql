ALTER TABLE catalog_schema.promotions
    ADD COLUMN budget_amount numeric(19,2),
    ADD COLUMN budget_claimed_amount numeric(19,2) NOT NULL DEFAULT 0;

CREATE TABLE catalog_schema.promotion_claims (
    promotion_claim_id varchar(255) PRIMARY KEY,
    promotion_id varchar(255) NOT NULL REFERENCES catalog_schema.promotions (promotion_id),
    merchant_id varchar(255) NOT NULL,
    source_type varchar(32) NOT NULL,
    source_id varchar(255) NOT NULL,
    discount_amount numeric(19,2) NOT NULL,
    status varchar(16) NOT NULL,
    created_at timestamp(6) NOT NULL,
    CONSTRAINT uk_promotion_claim_source UNIQUE (promotion_id, source_type, source_id)
);

CREATE TABLE product_schema.product_configuration_snapshot (
    configuration_id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255) NOT NULL,
    product_id varchar(255) NOT NULL,
    tracking_mode varchar(24) NOT NULL,
    unit_code varchar(24) NOT NULL,
    picking_policy varchar(16),
    created_at timestamp(6) NOT NULL
);
