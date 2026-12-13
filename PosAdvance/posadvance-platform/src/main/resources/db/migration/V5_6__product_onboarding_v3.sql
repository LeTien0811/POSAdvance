-- =====================================================================================
-- POSADVANCE PLATFORM — MIGRATION V5_6
-- Script: V5_6__product_onboarding_v3.sql
-- Description: Product Onboarding V3 - Creation Source, Onboarding State & Idempotency
-- Pattern: Zero-downtime Expand-only. Non-destructive.
-- =====================================================================================

-- 1. MỞ RỘNG BẢNG MERCHANT_PRODUCTS: THÊM CREATION_SOURCE
ALTER TABLE catalog_schema.merchant_products
    ADD COLUMN IF NOT EXISTS creation_source character varying(32) NOT NULL DEFAULT 'MANUAL';

-- Index hỗ trợ anti-join loại trừ template đã adopt theo merchant
CREATE INDEX IF NOT EXISTS idx_merchant_products_merchant_template
    ON catalog_schema.merchant_products (merchant_id, source_template_id);

-- 2. TẠO BẢNG QUẢN LÝ TRẠNG THÁI ONBOARDING CỦA MERCHANT
CREATE TABLE IF NOT EXISTS catalog_schema.merchant_product_onboarding (
    merchant_id character varying(255) NOT NULL,
    onboarding_status character varying(32) NOT NULL DEFAULT 'NOT_STARTED',
    experience_type character varying(32) NOT NULL DEFAULT 'SETUP_PRODUCT',
    created_at timestamp(6) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp(6) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_merchant_product_onboarding PRIMARY KEY (merchant_id),
    CONSTRAINT chk_onboarding_status CHECK (onboarding_status IN ('NOT_STARTED', 'IN_PROGRESS', 'SKIPPED', 'COMPLETED')),
    CONSTRAINT chk_experience_type CHECK (experience_type IN ('SETUP_PRODUCT', 'CREATED_PRODUCT', 'EDITED_PRODUCT', 'NO_PRODUCT', 'CREATED_AND_USE_TEMPLATE'))
);

-- 3. TẠO BẢNG QUẢN LÝ IDEMPOTENCY KEYS CHO CATALOG & ONBOARDING
CREATE TABLE IF NOT EXISTS catalog_schema.catalog_idempotency_keys (
    id uuid NOT NULL,
    merchant_id character varying(255) NOT NULL,
    idempotency_key character varying(128) NOT NULL,
    operation_type character varying(64) NOT NULL,
    request_hash character varying(64) NOT NULL,
    response_status integer NOT NULL,
    response_payload text,
    created_at timestamp(6) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_catalog_idempotency_keys PRIMARY KEY (id),
    CONSTRAINT uk_catalog_idempotency_key_merchant_op UNIQUE (merchant_id, operation_type, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_catalog_idempotency_lookup
    ON catalog_schema.catalog_idempotency_keys USING btree (merchant_id, idempotency_key);

