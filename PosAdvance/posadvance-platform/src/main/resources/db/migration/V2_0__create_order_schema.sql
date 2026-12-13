-- ============================================================================
-- V2_0__create_order_schema.sql
-- Create order_schema and tables for PosAdvance Order Domain
-- Solves missing order_schema from legacy microservices baseline.
-- Includes store_id (VARCHAR(255) NOT NULL) aligned with merchants_schema.stores.
-- ============================================================================

CREATE SCHEMA IF NOT EXISTS order_schema;

--
-- Table: orders
--
CREATE TABLE order_schema.orders (
    id uuid NOT NULL,
    store_id character varying(255) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    customer_id character varying(255),
    order_code character varying(255),
    qr_url text,
    payment_method character varying(50),
    total_amount numeric(19,4) NOT NULL,
    status character varying(50) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT orders_pkey PRIMARY KEY (id),
    CONSTRAINT uk_orders_order_code UNIQUE (order_code)
);

--
-- Table: order_items
--
CREATE TABLE order_schema.order_items (
    id uuid NOT NULL,
    order_id uuid NOT NULL,
    variant_id character varying(255) NOT NULL,
    sku character varying(255),
    product_name character varying(255) NOT NULL,
    base_unit character varying(50) NOT NULL,
    quantity numeric(19,4) NOT NULL,
    unit_price numeric(19,4) NOT NULL,
    base_cogs numeric(19,4),
    line_total numeric(19,4) NOT NULL,
    batch_deduction_metadata text,
    CONSTRAINT order_items_pkey PRIMARY KEY (id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id)
        REFERENCES order_schema.orders (id) ON DELETE CASCADE
);

--
-- Indexes for performance & query isolation
--
CREATE INDEX idx_orders_merchant_store ON order_schema.orders USING btree (merchant_id, store_id);
CREATE INDEX idx_orders_status ON order_schema.orders USING btree (status);
CREATE INDEX idx_orders_created_at ON order_schema.orders USING btree (created_at);
CREATE INDEX idx_order_items_order_id ON order_schema.order_items USING btree (order_id);
CREATE INDEX idx_order_items_variant_id ON order_schema.order_items USING btree (variant_id);
