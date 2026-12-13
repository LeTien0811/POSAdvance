-- =====================================================================================
-- POSADVANCE PLATFORM — MIGRATION V5_7
-- Script: V5_7__extract_product_schema.sql
-- Description: Product Module Extraction - Relocate Product Tables to product_schema
-- Pattern: Zero-downtime metadata schema transfer with backward-compatibility views.
-- =====================================================================================

-- 1. TẠO SCHEMA MỚI DÀNH RIÊNG CHO PRODUCT MODULE
CREATE SCHEMA IF NOT EXISTS product_schema;

-- 2. DI CHUYỂN BẢNG PRODUCT_TEMPLATES (SYSTEM PRODUCT LIBRARY)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'catalog_schema' AND table_name = 'product_templates' AND table_type = 'BASE TABLE') THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'product_schema' AND table_name = 'product_templates') THEN
            ALTER TABLE catalog_schema.product_templates SET SCHEMA product_schema;
        ELSE
            DROP TABLE catalog_schema.product_templates CASCADE;
        END IF;
    END IF;
END $$;

-- 3. DI CHUYỂN BẢNG MERCHANT_PRODUCTS (MERCHANT BUSINESS PRODUCT)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'catalog_schema' AND table_name = 'merchant_products' AND table_type = 'BASE TABLE') THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'product_schema' AND table_name = 'merchant_products') THEN
            ALTER TABLE catalog_schema.merchant_products SET SCHEMA product_schema;
        ELSE
            DROP TABLE catalog_schema.merchant_products CASCADE;
        END IF;
    END IF;
END $$;

-- 4. DI CHUYỂN BẢNG STORE_PRODUCT_SETTINGS (STORE EXCEPTION CONFIGURATION)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'catalog_schema' AND table_name = 'store_product_settings' AND table_type = 'BASE TABLE') THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'product_schema' AND table_name = 'store_product_settings') THEN
            ALTER TABLE catalog_schema.store_product_settings SET SCHEMA product_schema;
        ELSE
            DROP TABLE catalog_schema.store_product_settings CASCADE;
        END IF;
    END IF;
END $$;

-- 5. DI CHUYỂN BẢNG STORE_PRODUCT (LEGACY STORE VARIANT CONFIGURATION)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'catalog_schema' AND table_name = 'store_product' AND table_type = 'BASE TABLE') THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'product_schema' AND table_name = 'store_product') THEN
            ALTER TABLE catalog_schema.store_product SET SCHEMA product_schema;
        ELSE
            DROP TABLE catalog_schema.store_product CASCADE;
        END IF;
    END IF;
END $$;

-- 6. DI CHUYỂN BẢNG MERCHANT_PRODUCT_ONBOARDING (SETUP WIZARD & ADOPTION STATE)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'catalog_schema' AND table_name = 'merchant_product_onboarding' AND table_type = 'BASE TABLE') THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'product_schema' AND table_name = 'merchant_product_onboarding') THEN
            ALTER TABLE catalog_schema.merchant_product_onboarding SET SCHEMA product_schema;
        ELSE
            DROP TABLE catalog_schema.merchant_product_onboarding CASCADE;
        END IF;
    END IF;
END $$;

-- 7. DI CHUYỂN VÀ ĐỔI TÊN BẢNG CATALOG_IDEMPOTENCY_KEYS -> PRODUCT_IDEMPOTENCY_KEYS
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'catalog_schema' AND table_name = 'catalog_idempotency_keys' AND table_type = 'BASE TABLE') THEN
        IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'product_schema' AND table_name = 'product_idempotency_keys') THEN
            ALTER TABLE catalog_schema.catalog_idempotency_keys SET SCHEMA product_schema;
            ALTER TABLE product_schema.catalog_idempotency_keys RENAME TO product_idempotency_keys;
        ELSE
            DROP TABLE catalog_schema.catalog_idempotency_keys CASCADE;
        END IF;
    END IF;
END $$;

-- 8. TẠO CÁC COMPATIBILITY VIEWS TRONG CATALOG_SCHEMA ĐỂ BẢO VỆ CÁC CÂU LỆNH NATIVE SQL CŨ
CREATE OR REPLACE VIEW catalog_schema.product_templates AS 
    SELECT * FROM product_schema.product_templates;

CREATE OR REPLACE VIEW catalog_schema.merchant_products AS 
    SELECT * FROM product_schema.merchant_products;

CREATE OR REPLACE VIEW catalog_schema.store_product_settings AS 
    SELECT * FROM product_schema.store_product_settings;

CREATE OR REPLACE VIEW catalog_schema.store_product AS 
    SELECT * FROM product_schema.store_product;

CREATE OR REPLACE VIEW catalog_schema.merchant_product_onboarding AS 
    SELECT * FROM product_schema.merchant_product_onboarding;

CREATE OR REPLACE VIEW catalog_schema.catalog_idempotency_keys AS 
    SELECT * FROM product_schema.product_idempotency_keys;
