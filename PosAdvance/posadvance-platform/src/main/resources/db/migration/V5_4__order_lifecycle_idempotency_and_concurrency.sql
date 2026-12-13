-- =====================================================================================
-- POSADVANCE PLATFORM — MIGRATION V5_4
-- Script: V5_4__order_lifecycle_idempotency_and_concurrency.sql
-- Description: Add version column for optimistic locking, item_type for product identity,
--              and idempotency key registry table.
-- Pattern: Zero-downtime Expand-only. Non-destructive.
-- =====================================================================================

-- 1. MỞ RỘNG BẢNG ORDERS: THÊM VERSION ĐỂ HỖ TRỢ JPA OPTIMISTIC LOCKING VÀ UPDATED_AT
ALTER TABLE order_schema.orders
    ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS updated_at timestamp(6) without time zone DEFAULT CURRENT_TIMESTAMP;

-- 2. MỞ RỘNG BẢNG ORDER_ITEMS: THÊM ITEM_TYPE PHÂN BIỆT RÕ CATALOG / LEGACY / MANUAL
ALTER TABLE order_schema.order_items
    ADD COLUMN IF NOT EXISTS item_type character varying(32) NOT NULL DEFAULT 'CATALOG';

-- Cho phép variant_id là nullable đối với các item CATALOG mới
ALTER TABLE order_schema.order_items ALTER COLUMN variant_id DROP NOT NULL;

-- Cập nhật dữ liệu lịch sử chưa được ánh xạ hoặc không có merchant_product_id thành LEGACY
UPDATE order_schema.order_items
SET item_type = 'LEGACY'
WHERE merchant_product_id IS NULL OR identity_resolution_status = 'UNRESOLVED';

-- 3. TẠO BẢNG QUẢN LÝ IDEMPOTENCY KEYS (CHỐNG TRÙNG LẶP GIAO DỊCH VÀ CHUYỂN TRẠNG THÁI)
CREATE TABLE IF NOT EXISTS order_schema.order_idempotency_keys (
    id uuid NOT NULL,
    merchant_id character varying(255) NOT NULL,
    idempotency_key character varying(128) NOT NULL,
    operation_type character varying(64) NOT NULL,
    request_hash character varying(64) NOT NULL,
    response_status integer NOT NULL,
    response_payload text,
    order_id uuid,
    created_at timestamp(6) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp(6) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_order_idempotency_keys PRIMARY KEY (id),
    CONSTRAINT uk_order_idempotency_key_merchant_op UNIQUE (merchant_id, operation_type, idempotency_key)
);

-- Index phục vụ tra cứu nhanh idempotency key theo merchant
CREATE INDEX IF NOT EXISTS idx_order_idempotency_lookup
    ON order_schema.order_idempotency_keys USING btree (merchant_id, idempotency_key);
