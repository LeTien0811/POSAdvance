-- =====================================================================================
-- POSADVANCE PLATFORM — MIGRATION V5_3
-- Script: V5_3__order_schema_tax_and_identity_v2.sql
-- Description: Expand order schema for Tax Core integration and identity resolution.
-- Pattern: Zero-downtime Expand-Contract. Non-destructive expand phase.
-- Safety: NO illegal defaults (NO DEFAULT 0.1000, NO DEFAULT TRUE, NO DEFAULT 'CREDIT_METHOD').
-- Separation of Concerns: Schema DDL only; historical backfill is separated to prevent corruption.
-- =====================================================================================

-- 1. MỞ RỘNG BẢNG ORDERS (CẤP ĐỘ ĐƠN HÀNG)
ALTER TABLE order_schema.orders
    ADD COLUMN IF NOT EXISTS total_taxable_base numeric(19,4),
    ADD COLUMN IF NOT EXISTS total_vat_amount numeric(19,4),
    ADD COLUMN IF NOT EXISTS total_non_taxable_amount numeric(19,4),
    ADD COLUMN IF NOT EXISTS total_outside_scope_amount numeric(19,4),
    ADD COLUMN IF NOT EXISTS total_order_discount numeric(19,4) DEFAULT 0,
    ADD COLUMN IF NOT EXISTS price_includes_tax boolean,
    ADD COLUMN IF NOT EXISTS tax_policy_version character varying(64),
    ADD COLUMN IF NOT EXISTS tax_calculation_method character varying(32),
    ADD COLUMN IF NOT EXISTS tax_calculation_status character varying(32) NOT NULL DEFAULT 'UNCLASSIFIED_LEGACY',
    ADD COLUMN IF NOT EXISTS taxpayer_profile_version character varying(64),
    ADD COLUMN IF NOT EXISTS tax_point_at timestamp(6) without time zone,
    ADD COLUMN IF NOT EXISTS snapshot_version character varying(32),
    ADD COLUMN IF NOT EXISTS tax_quote_snapshot jsonb;

-- 2. MỞ RỘNG BẢNG ORDER_ITEMS (CẤP ĐỘ TỪNG DÒNG HÀNG)
ALTER TABLE order_schema.order_items
    ADD COLUMN IF NOT EXISTS merchant_product_id character varying(255),
    ADD COLUMN IF NOT EXISTS identity_resolution_status character varying(32) NOT NULL DEFAULT 'UNRESOLVED',
    ADD COLUMN IF NOT EXISTS mapping_evidence character varying(255),
    ADD COLUMN IF NOT EXISTS price_includes_tax boolean,
    ADD COLUMN IF NOT EXISTS tax_category character varying(32),
    ADD COLUMN IF NOT EXISTS tax_rate_code character varying(32),
    ADD COLUMN IF NOT EXISTS vat_rate numeric(6,4),
    ADD COLUMN IF NOT EXISTS taxable_base numeric(19,4),
    ADD COLUMN IF NOT EXISTS vat_amount numeric(19,4),
    ADD COLUMN IF NOT EXISTS non_taxable_amount numeric(19,4),
    ADD COLUMN IF NOT EXISTS outside_scope_amount numeric(19,4),
    ADD COLUMN IF NOT EXISTS allocated_order_discount numeric(19,4) DEFAULT 0,
    ADD COLUMN IF NOT EXISTS tax_rule_id character varying(64),
    ADD COLUMN IF NOT EXISTS tax_rule_version character varying(64),
    ADD COLUMN IF NOT EXISTS legal_reference character varying(128),
    ADD COLUMN IF NOT EXISTS rounding_evidence character varying(255);

-- 3. TẠO INDEXES PHỤC VỤ TRUY VẤN VÀ ĐỐI SOÁT KIỂM TOÁN
CREATE INDEX IF NOT EXISTS idx_orders_tax_policy
    ON order_schema.orders USING btree (tax_policy_version)
    WHERE tax_policy_version IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_orders_tax_status
    ON order_schema.orders USING btree (merchant_id, tax_calculation_status);

CREATE INDEX IF NOT EXISTS idx_order_items_merchant_product_id
    ON order_schema.order_items USING btree (merchant_product_id)
    WHERE merchant_product_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_order_items_resolution_status
    ON order_schema.order_items USING btree (identity_resolution_status);

-- 4. BÌNH LUẬN TÀI LIỆU HÓA RÀNG BUỘC PHÁP LÝ VÀ NGỮ NGHĨA SCHEMA
COMMENT ON COLUMN order_schema.orders.tax_calculation_status IS
    'Trạng thái tính thuế: CALCULATED/COMPUTED (đã tính theo quy tắc), UNCLASSIFIED_LEGACY (đơn lịch sử), FAILED_CLOSED';
COMMENT ON COLUMN order_schema.orders.tax_quote_snapshot IS
    'Bản chụp JSONB bất biến kết quả tính thuế (OrderTaxSnapshot V1.0.0) phục vụ đối soát và báo cáo thuế';
COMMENT ON COLUMN order_schema.order_items.identity_resolution_status IS
    'Trạng thái định danh mặt hàng: VERIFIED_CATALOG_MAPPING (đã map sang Catalog của Merchant), UNRESOLVED (chưa thể phân giải)';
