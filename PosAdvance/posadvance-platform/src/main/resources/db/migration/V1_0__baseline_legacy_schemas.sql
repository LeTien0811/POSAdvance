-- ============================================================================
-- V1_0__baseline_legacy_schemas.sql
-- Baseline DDL for PosAdvance 3 legacy business schemas:
-- 1. merchants_schema (10 tables, including legacy staff_store_assigments)
-- 2. authorization_schema (9 tables)
-- 3. catalog_schema (29 tables: catalog + inventory)
-- Extracted from live PostgreSQL 15 database fintech_platform.
-- NOTE: This migration is skipped on live database via baseline-version = 1.0.
-- It executes on fresh/empty databases to construct the initial baseline.
-- ============================================================================

--
-- PostgreSQL database dump
--


-- Dumped from database version 15.18 (Debian 15.18-1.pgdg13+1)
-- Dumped by pg_dump version 15.18 (Debian 15.18-1.pgdg13+1)

SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;

--
-- Name: authorization_schema; Type: SCHEMA; Schema: -; Owner: vance
--

CREATE SCHEMA IF NOT EXISTS authorization_schema;



--
-- Name: catalog_schema; Type: SCHEMA; Schema: -; Owner: vance
--

CREATE SCHEMA IF NOT EXISTS catalog_schema;



--
-- Name: merchants_schema; Type: SCHEMA; Schema: -; Owner: vance
--

CREATE SCHEMA IF NOT EXISTS merchants_schema;



SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: authorization_decisions; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.authorization_decisions (
    decision_id character varying(255) NOT NULL,
    action_code character varying(255) NOT NULL,
    authorization_version integer,
    caller_service character varying(255) NOT NULL,
    context_data text NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    decision character varying(255) NOT NULL,
    keycloak_user_id character varying(255) NOT NULL,
    latency_ms bigint,
    membership_id character varying(255) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    reason_code character varying(255) NOT NULL,
    request_id character varying(255),
    resource_id character varying(255),
    resource_type character varying(255),
    store_id character varying(255) NOT NULL,
    trace_id character varying(255)
);



--
-- Name: authorization_membership_stores; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.authorization_membership_stores (
    store_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    membership_id character varying(255) NOT NULL,
    source_version bigint NOT NULL,
    status character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL
);



--
-- Name: authorization_memberships; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.authorization_memberships (
    membership_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    membership_type character varying(255) NOT NULL,
    membership_scope character varying(255) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    source_updated_at timestamp(6) without time zone,
    source_version bigint NOT NULL,
    status character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    uuid character varying(255) NOT NULL
);



--
-- Name: business_roles; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.business_roles (
    role_id character varying(255) NOT NULL,
    code character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by character varying(255),
    description text NOT NULL,
    is_system_role boolean DEFAULT false NOT NULL,
    merchant_id character varying(255),
    name character varying(255) NOT NULL,
    role_scope text DEFAULT 'SYSTEM'::text NOT NULL,
    status character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT business_roles_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying, 'ARCHIVED'::character varying])::text[])))
);



--
-- Name: membership_roles; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.membership_roles (
    membership_id character varying(255) NOT NULL,
    role_id character varying(255) NOT NULL,
    assigned_at timestamp(6) without time zone NOT NULL,
    assigned_by character varying(255) NOT NULL
);



--
-- Name: merchant_outbox_events; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.merchant_outbox_events (
    merchant_outbox_event_id character varying(255) NOT NULL,
    aggregate_id character varying(255) NOT NULL,
    aggregate_type character varying(255) NOT NULL,
    attempts integer DEFAULT 0 NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    event_key character varying(255) NOT NULL,
    event_type character varying(255) NOT NULL,
    event_version integer NOT NULL,
    failure text,
    payload text NOT NULL,
    published_at timestamp(6) without time zone,
    status character varying(255) NOT NULL,
    topic character varying(255) NOT NULL
);



--
-- Name: permissions; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.permissions (
    permission_id character varying(255) DEFAULT (gen_random_uuid())::character varying NOT NULL,
    action character varying(255) NOT NULL,
    code character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    description text NOT NULL,
    resource character varying(255) NOT NULL,
    service_code character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT permissions_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying, 'ARCHIVED'::character varying])::text[])))
);



--
-- Name: processed_events; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.processed_events (
    id character varying(255) NOT NULL,
    aggregate_id character varying(255),
    aggregate_type character varying(255),
    aggregate_version bigint,
    attempts integer NOT NULL,
    event_id character varying(255) NOT NULL,
    event_payload text NOT NULL,
    event_type character varying(255) NOT NULL,
    event_version integer,
    first_received_at timestamp(6) without time zone NOT NULL,
    last_attempt_at timestamp(6) without time zone,
    last_error text,
    offset_value bigint,
    partition_id integer,
    processed_at timestamp(6) without time zone,
    schema_version integer,
    source_service character varying(255),
    status character varying(255) NOT NULL,
    topic character varying(255)
);



--
-- Name: role_permissions; Type: TABLE; Schema: authorization_schema; Owner: vance
--

CREATE TABLE authorization_schema.role_permissions (
    permission_id character varying(255) NOT NULL,
    role_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by character varying(255) NOT NULL
);



--
-- Name: inventory_balances; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.inventory_balances (
    balance_id character varying(255) NOT NULL,
    average_unit_cost numeric(19,4) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_id character varying(255) NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    on_hand_qty numeric(19,4) NOT NULL,
    store_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    version bigint NOT NULL
);



--
-- Name: inventory_movements; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.inventory_movements (
    movement_id character varying(255) NOT NULL,
    created_by_membership_id character varying(255),
    idempotency_key character varying(128) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    movement_type character varying(32) NOT NULL,
    occurred_at timestamp(6) without time zone NOT NULL,
    quantity_delta numeric(19,4) NOT NULL,
    recorded_at timestamp(6) without time zone NOT NULL,
    reversal_of_movement_id character varying(255),
    source_id character varying(255) NOT NULL,
    source_line_id character varying(255),
    source_type character varying(32) NOT NULL,
    store_id character varying(255) NOT NULL,
    unit_cost numeric(19,4),
    CONSTRAINT inventory_movements_movement_type_check CHECK (((movement_type)::text = ANY ((ARRAY['OPENING_BALANCE'::character varying, 'RECEIPT'::character varying, 'SALE'::character varying, 'SALE_RETURN'::character varying, 'TRANSFER_IN'::character varying, 'TRANSFER_OUT'::character varying, 'ADJUSTMENT_IN'::character varying, 'ADJUSTMENT_OUT'::character varying, 'DAMAGE_OUT'::character varying, 'INTERNAL_USE'::character varying, 'SUPPLIER_RETURN'::character varying, 'OTHER_OUT'::character varying])::text[])))
);



--
-- Name: merchant_product_base_prices; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.merchant_product_base_prices (
    merchant_product_base_price_id character varying(255) NOT NULL,
    base_sale_price numeric(19,4) NOT NULL,
    cost_pricing_method character varying(32),
    cost_pricing_value numeric(9,4),
    currency_code character varying(3) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    pricing_mode character varying(32) NOT NULL,
    rounding_increment numeric(19,4),
    status character varying(16) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_membership_id character varying(255),
    version bigint NOT NULL,
    CONSTRAINT merchant_product_base_prices_cost_pricing_method_check CHECK (((cost_pricing_method)::text = ANY ((ARRAY['COST_PLUS'::character varying, 'TARGET_MARGIN'::character varying])::text[]))),
    CONSTRAINT merchant_product_base_prices_pricing_mode_check CHECK (((pricing_mode)::text = ANY ((ARRAY['MANUAL'::character varying, 'SUGGEST_FROM_COST'::character varying, 'AUTO_FROM_COST'::character varying])::text[])))
);



--
-- Name: merchant_products; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.merchant_products (
    product_id character varying(255) NOT NULL,
    barcode character varying(64),
    category_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255) NOT NULL,
    image_url text,
    merchant_id character varying(255) NOT NULL,
    name character varying(200) NOT NULL,
    sku character varying(64),
    source_template_id character varying(255),
    status character varying(16) NOT NULL,
    store_id character varying(255),
    tax_profile_code character varying(50),
    track_inventory boolean NOT NULL,
    unit_code character varying(24) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_membership_id character varying(255),
    version bigint NOT NULL
);



--
-- Name: product; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.product (
    id character varying(255) NOT NULL,
    base_unit character varying(255),
    category_id character varying(255) NOT NULL,
    created_at timestamp(6) with time zone,
    description text,
    merchant_id character varying(255) NOT NULL,
    name character varying(255) NOT NULL,
    updated_at timestamp(6) with time zone
);



--
-- Name: product_categories; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.product_categories (
    category_id character varying(255) NOT NULL,
    activity_code character varying(50),
    code character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255),
    merchant_id character varying(255),
    name character varying(120) NOT NULL,
    scope character varying(12) NOT NULL,
    sort_order integer NOT NULL,
    status character varying(16) NOT NULL,
    store_id character varying(255),
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_membership_id character varying(255),
    CONSTRAINT product_categories_scope_check CHECK (((scope)::text = ANY ((ARRAY['SYSTEM'::character varying, 'MERCHANT'::character varying, 'STORE'::character varying])::text[])))
);



--
-- Name: product_price; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.product_price (
    id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    effective_date timestamp(6) without time zone NOT NULL,
    end_date timestamp(6) without time zone,
    is_active boolean NOT NULL,
    price_type character varying(255) NOT NULL,
    retail_price numeric(38,2) NOT NULL,
    variant_id character varying(255) NOT NULL,
    CONSTRAINT product_price_price_type_check CHECK (((price_type)::text = ANY ((ARRAY['REGULAR'::character varying, 'PROMO'::character varying])::text[])))
);



--
-- Name: product_price_history; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.product_price_history (
    price_history_id character varying(255) NOT NULL,
    change_type character varying(32) NOT NULL,
    changed_by_membership_id character varying(255),
    created_at timestamp(6) without time zone NOT NULL,
    effective_at timestamp(6) without time zone,
    merchant_id character varying(255),
    merchant_product_id character varying(255),
    new_config_snapshot text,
    new_price numeric(19,4),
    old_config_snapshot text,
    old_price numeric(19,4),
    price_scope character varying(32) NOT NULL,
    product_id character varying(255),
    reason character varying(255),
    source_history_id character varying(255),
    source_movement_id character varying(255),
    source_pricing_id character varying(255),
    store_id character varying(255),
    CONSTRAINT product_price_history_change_type_check CHECK (((change_type)::text = ANY ((ARRAY['CREATED'::character varying, 'UPDATED'::character varying, 'DEACTIVATED'::character varying, 'REUSED'::character varying, 'COST_CHANGE'::character varying, 'IMPORT'::character varying, 'EXPIRED'::character varying])::text[]))),
    CONSTRAINT product_price_history_price_scope_check CHECK (((price_scope)::text = ANY ((ARRAY['SYSTEM_PRODUCT'::character varying, 'MERCHANT_PRODUCT'::character varying, 'STORE_PRODUCT'::character varying, 'SCHEDULED_PRICING'::character varying])::text[])))
);



--
-- Name: product_templates; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.product_templates (
    template_id character varying(255) NOT NULL,
    category_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    default_tax_profile_code character varying(50),
    image_url text,
    name character varying(200) NOT NULL,
    status character varying(16) NOT NULL,
    template_code character varying(64) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL
);

--
-- Name: promotion_items; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.promotion_items (
    promotion_item_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    min_quantity numeric(19,4) NOT NULL,
    pricing_method character varying(32) NOT NULL,
    promotion_id character varying(255) NOT NULL,
    value numeric(19,4) NOT NULL,
    CONSTRAINT promotion_items_pricing_method_check CHECK (((pricing_method)::text = ANY ((ARRAY['FIXED_PRICE'::character varying, 'PERCENT_OFF'::character varying, 'AMOUNT_OFF'::character varying])::text[])))
);



--
-- Name: promotion_stores; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.promotion_stores (
    id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_id character varying(255) NOT NULL,
    promotion_id character varying(255) NOT NULL,
    store_id character varying(255) NOT NULL
);



--
-- Name: promotions; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.promotions (
    promotion_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255),
    description character varying(500),
    ends_at timestamp(6) without time zone NOT NULL,
    merchant_id character varying(255) NOT NULL,
    name character varying(160) NOT NULL,
    scope_type character varying(32) NOT NULL,
    starts_at timestamp(6) without time zone NOT NULL,
    status character varying(16) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_membership_id character varying(255),
    version bigint NOT NULL,
    CONSTRAINT promotions_scope_type_check CHECK (((scope_type)::text = ANY ((ARRAY['MERCHANT'::character varying, 'STORE'::character varying])::text[]))),
    CONSTRAINT promotions_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PUBLISHED'::character varying, 'CANCELLED'::character varying])::text[])))
);



--
-- Name: scheduled_product_pricings; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.scheduled_product_pricings (
    pricing_id character varying(255) NOT NULL,
    base_sale_price numeric(19,4),
    cost_pricing_method character varying(32),
    cost_pricing_value numeric(9,4),
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255),
    ends_at timestamp(6) without time zone NOT NULL,
    merchant_id character varying(255) NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    pricing_mode character varying(32) NOT NULL,
    rounding_increment numeric(19,4),
    starts_at timestamp(6) without time zone NOT NULL,
    status character varying(16) NOT NULL,
    store_id character varying(255),
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_membership_id character varying(255),
    version bigint NOT NULL,
    CONSTRAINT scheduled_product_pricings_cost_pricing_method_check CHECK (((cost_pricing_method)::text = ANY ((ARRAY['COST_PLUS'::character varying, 'TARGET_MARGIN'::character varying])::text[]))),
    CONSTRAINT scheduled_product_pricings_pricing_mode_check CHECK (((pricing_mode)::text = ANY ((ARRAY['MANUAL'::character varying, 'SUGGEST_FROM_COST'::character varying, 'AUTO_FROM_COST'::character varying])::text[]))),
    CONSTRAINT scheduled_product_pricings_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PUBLISHED'::character varying, 'CANCELLED'::character varying])::text[])))
);



--
-- Name: stock_daily_close_items; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_daily_close_items (
    close_item_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    movement_count integer NOT NULL,
    total_sold_qty numeric(19,4) NOT NULL,
    daily_close_id character varying(255) NOT NULL
);



--
-- Name: stock_daily_close_movement_refs; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_daily_close_movement_refs (
    ref_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    movement_id character varying(255) NOT NULL,
    daily_close_id character varying(255) NOT NULL
);



--
-- Name: stock_daily_closes; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_daily_closes (
    daily_close_id character varying(255) NOT NULL,
    business_date date NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    notes character varying(500),
    posted_at timestamp(6) without time zone,
    posted_by_membership_id character varying(255),
    status character varying(32) NOT NULL,
    store_id character varying(255) NOT NULL,
    total_movement_count integer NOT NULL,
    total_sale_quantity numeric(19,4) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT stock_daily_closes_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'POSTED'::character varying, 'CANCELLED'::character varying])::text[])))
);



--
-- Name: stock_issue_items; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_issue_items (
    voucher_item_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    quantity_issued numeric(19,4) NOT NULL,
    reason character varying(255),
    voucher_id character varying(255) NOT NULL
);



--
-- Name: stock_issue_vouchers; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_issue_vouchers (
    voucher_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255) NOT NULL,
    issue_type character varying(32) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    notes character varying(500),
    posted_at timestamp(6) without time zone,
    posted_by_membership_id character varying(255),
    status character varying(32) NOT NULL,
    store_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    voucher_no character varying(64) NOT NULL,
    CONSTRAINT stock_issue_vouchers_issue_type_check CHECK (((issue_type)::text = ANY ((ARRAY['DAMAGE'::character varying, 'INTERNAL_USE'::character varying, 'SUPPLIER_RETURN'::character varying, 'OTHER'::character varying])::text[]))),
    CONSTRAINT stock_issue_vouchers_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'POSTED'::character varying, 'CANCELLED'::character varying])::text[])))
);



--
-- Name: stock_receipt_items; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_receipt_items (
    receipt_item_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    line_total numeric(19,4) NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    notes character varying(255),
    quantity_received numeric(19,4) NOT NULL,
    unit_cost numeric(19,4) NOT NULL,
    receipt_id character varying(255) NOT NULL
);



--
-- Name: stock_receipts; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_receipts (
    receipt_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    notes character varying(500),
    posted_at timestamp(6) without time zone,
    posted_by_membership_id character varying(255),
    receipt_no character varying(64) NOT NULL,
    receipt_type character varying(32) NOT NULL,
    received_at timestamp(6) without time zone,
    status character varying(32) NOT NULL,
    store_id character varying(255) NOT NULL,
    supplier_invoice_date date,
    supplier_invoice_number character varying(64),
    supplier_name character varying(200),
    supplier_tax_code character varying(32),
    total_amount numeric(19,4),
    updated_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT stock_receipts_receipt_type_check CHECK (((receipt_type)::text = ANY ((ARRAY['PURCHASE'::character varying, 'OPENING_BALANCE'::character varying])::text[]))),
    CONSTRAINT stock_receipts_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'POSTED'::character varying, 'CANCELLED'::character varying])::text[])))
);



--
-- Name: stock_take_adjustment_items; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_take_adjustment_items (
    item_id character varying(255) NOT NULL,
    actual_quantity numeric(19,4) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    difference_quantity numeric(19,4) NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    reason character varying(255),
    system_quantity numeric(19,4) NOT NULL,
    adjustment_id character varying(255) NOT NULL
);



--
-- Name: stock_take_adjustments; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_take_adjustments (
    adjustment_id character varying(255) NOT NULL,
    adjustment_no character varying(64) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    notes character varying(500),
    posted_at timestamp(6) without time zone,
    posted_by_membership_id character varying(255),
    status character varying(32) NOT NULL,
    store_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT stock_take_adjustments_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'POSTED'::character varying, 'CANCELLED'::character varying])::text[])))
);



--
-- Name: stock_transfer_items; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_transfer_items (
    transfer_item_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    notes character varying(255),
    quantity numeric(19,4) NOT NULL,
    transfer_id character varying(255) NOT NULL
);



--
-- Name: stock_transfers; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.stock_transfers (
    transfer_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    created_by_membership_id character varying(255) NOT NULL,
    dispatched_at timestamp(6) without time zone,
    dispatched_by_membership_id character varying(255),
    from_store_id character varying(255) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    notes character varying(500),
    received_at timestamp(6) without time zone,
    received_by_membership_id character varying(255),
    status character varying(32) NOT NULL,
    to_store_id character varying(255) NOT NULL,
    transfer_no character varying(64) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT stock_transfers_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'IN_TRANSIT'::character varying, 'RECEIVED'::character varying, 'CANCELLED'::character varying])::text[])))
);



--
-- Name: store_product; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.store_product (
    id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    custom_price numeric(38,2),
    is_available boolean NOT NULL,
    merchant_id character varying(255) NOT NULL,
    min_stock_alert integer,
    store_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    variant_id character varying(255) NOT NULL
);



--
-- Name: store_product_base_prices; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.store_product_base_prices (
    store_product_base_price_id character varying(255) NOT NULL,
    base_sale_price numeric(19,4) NOT NULL,
    currency_code character varying(3) NOT NULL,
    merchant_id character varying(255) NOT NULL,
    merchant_product_id character varying(255) NOT NULL,
    status character varying(16) NOT NULL,
    store_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_membership_id character varying(255),
    version bigint NOT NULL
);



--
-- Name: store_product_settings; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.store_product_settings (
    setting_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    inventory_tracking_mode character varying(32),
    is_enabled boolean NOT NULL,
    merchant_id character varying(255) NOT NULL,
    product_id character varying(255) NOT NULL,
    reason character varying(255),
    store_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_membership_id character varying(255) NOT NULL,
    CONSTRAINT store_product_settings_inventory_tracking_mode_check CHECK (((inventory_tracking_mode)::text = ANY ((ARRAY['TRACKED'::character varying, 'UNTRACKED'::character varying])::text[])))
);



--
-- Name: system_product_base_prices; Type: TABLE; Schema: catalog_schema; Owner: vance
--

CREATE TABLE catalog_schema.system_product_base_prices (
    system_product_base_price_id character varying(255) NOT NULL,
    base_sale_price numeric(19,4) NOT NULL,
    currency_code character varying(3) NOT NULL,
    product_id character varying(255) NOT NULL,
    status character varying(16) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    updated_by_system_user_id character varying(255),
    version bigint NOT NULL
);



--
-- Name: business_activities; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.business_activities (
    activities_id character varying(255) NOT NULL,
    code character varying(50) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    description character varying(255) NOT NULL,
    group_code character varying(255) NOT NULL,
    name character varying(255) NOT NULL,
    sort_order integer NOT NULL,
    status character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL
);



--
-- Name: merchant; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.merchant (
    merchant_id character varying(255) NOT NULL,
    business_registration_no character varying(255),
    created_at timestamp(6) without time zone NOT NULL,
    display_name character varying(255) NOT NULL,
    email character varying(255),
    legal_address character varying(255) NOT NULL,
    legal_name character varying(255) NOT NULL,
    phone character varying(255),
    representative_name character varying(255) NOT NULL,
    status character varying(255),
    tax_code character varying(50),
    updated_at timestamp(6) without time zone NOT NULL
);



--
-- Name: merchant_business_activities; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.merchant_business_activities (
    id character varying(255) NOT NULL,
    activities_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    is_primary boolean NOT NULL,
    merchant_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL
);



--
-- Name: merchant_membership; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.merchant_membership (
    membership_id character varying(255) NOT NULL,
    date_of_birth date,
    email character varying(255),
    first_name character varying(255),
    joined_at timestamp(6) without time zone NOT NULL,
    last_name character varying(255),
    membership_type character varying(255) NOT NULL,
    membership_scope character varying(255) NOT NULL,
    membership_version bigint NOT NULL,
    merchant_id character varying(255) NOT NULL,
    phone character varying(255),
    status character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    uuid character varying(255) NOT NULL
);



--
-- Name: merchant_outbox_events; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.merchant_outbox_events (
    merchant_outbox_event_id character varying(255) NOT NULL,
    aggregate_id character varying(255) NOT NULL,
    aggregate_type character varying(255) NOT NULL,
    aggregate_version bigint,
    attempts integer DEFAULT 0 NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    event_id character varying(255) NOT NULL,
    event_key character varying(255) NOT NULL,
    event_type character varying(255) NOT NULL,
    event_version integer NOT NULL,
    failure text,
    occurred_at timestamp(6) without time zone NOT NULL,
    payload text NOT NULL,
    published_at timestamp(6) without time zone,
    schema_version integer NOT NULL,
    source_service character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    topic character varying(255) NOT NULL,
    trace_id character varying(255)
);



--
-- Name: staff_store_assigments; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.staff_store_assigments (
    assignment_id character varying(255) NOT NULL,
    effective_from timestamp(6) without time zone NOT NULL,
    effective_to timestamp(6) without time zone NOT NULL,
    membership_id character varying(255) NOT NULL,
    status smallint NOT NULL,
    store_id character varying(255) NOT NULL,
    CONSTRAINT staff_store_assigments_status_check CHECK (((status >= 0) AND (status <= 2)))
);



--
-- Name: staff_store_assignments; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.staff_store_assignments (
    assignment_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    effective_from timestamp(6) without time zone NOT NULL,
    effective_to timestamp(6) without time zone,
    membership_id character varying(255) NOT NULL,
    status character varying(20) NOT NULL,
    store_id character varying(255) NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL,
    CONSTRAINT staff_store_assignments_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'WORKING'::character varying, 'LEAVED'::character varying])::text[])))
);



--
-- Name: staffing_request; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.staffing_request (
    staffing_request_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_id character varying(255) NOT NULL,
    reason character varying(255),
    request_type character varying(255) NOT NULL,
    requested_by_membership_id character varying(255) NOT NULL,
    review_note character varying(255),
    reviewed_at timestamp(6) without time zone,
    reviewed_by_membership_id character varying(255),
    status character varying(255) NOT NULL,
    store_id character varying(255),
    updated_at timestamp(6) without time zone NOT NULL,
    workflow_instance_key character varying(255)
);



--
-- Name: store_business_activities; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.store_business_activities (
    store_id character varying(255) NOT NULL,
    activities_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    is_primary boolean NOT NULL
);



--
-- Name: stores; Type: TABLE; Schema: merchants_schema; Owner: vance
--

CREATE TABLE merchants_schema.stores (
    stores_id character varying(255) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    merchant_id character varying(255) NOT NULL,
    receipt_footer character varying(255),
    receipt_header character varying(255),
    status character varying(20) NOT NULL,
    store_address character varying(255) NOT NULL,
    store_name character varying(255) NOT NULL,
    store_phone character varying(255) NOT NULL,
    store_type character varying(255) NOT NULL,
    store_version bigint NOT NULL,
    updated_at timestamp(6) without time zone NOT NULL
);



--
-- Name: authorization_decisions authorization_decisions_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.authorization_decisions
    ADD CONSTRAINT authorization_decisions_pkey PRIMARY KEY (decision_id);


--
-- Name: authorization_membership_stores authorization_membership_stores_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.authorization_membership_stores
    ADD CONSTRAINT authorization_membership_stores_pkey PRIMARY KEY (store_id);


--
-- Name: authorization_memberships authorization_memberships_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.authorization_memberships
    ADD CONSTRAINT authorization_memberships_pkey PRIMARY KEY (membership_id);


--
-- Name: business_roles business_roles_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.business_roles
    ADD CONSTRAINT business_roles_pkey PRIMARY KEY (role_id);


--
-- Name: membership_roles membership_roles_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.membership_roles
    ADD CONSTRAINT membership_roles_pkey PRIMARY KEY (membership_id, role_id);


--
-- Name: merchant_outbox_events merchant_outbox_events_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.merchant_outbox_events
    ADD CONSTRAINT merchant_outbox_events_pkey PRIMARY KEY (merchant_outbox_event_id);


--
-- Name: permissions permissions_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.permissions
    ADD CONSTRAINT permissions_pkey PRIMARY KEY (permission_id);


--
-- Name: processed_events processed_events_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.processed_events
    ADD CONSTRAINT processed_events_pkey PRIMARY KEY (id);


--
-- Name: role_permissions role_permissions_pkey; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.role_permissions
    ADD CONSTRAINT role_permissions_pkey PRIMARY KEY (permission_id, role_id);


--
-- Name: business_roles uk432y8nxpffejdm53p9us0wfa7; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.business_roles
    ADD CONSTRAINT uk432y8nxpffejdm53p9us0wfa7 UNIQUE (merchant_id, code);


--
-- Name: permissions uk7lcb6glmvwlro3p2w2cewxtvd; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.permissions
    ADD CONSTRAINT uk7lcb6glmvwlro3p2w2cewxtvd UNIQUE (code);


--
-- Name: authorization_membership_stores uk9yo4rff1nf6ve0o7rgyyjj0ac; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.authorization_membership_stores
    ADD CONSTRAINT uk9yo4rff1nf6ve0o7rgyyjj0ac UNIQUE (membership_id, store_id);


--
-- Name: processed_events ukeh7hckmkmtw52e4abs8sorqby; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.processed_events
    ADD CONSTRAINT ukeh7hckmkmtw52e4abs8sorqby UNIQUE (event_id);


--
-- Name: business_roles ukk5bsv0jwewlpbi1exsol8gq20; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.business_roles
    ADD CONSTRAINT ukk5bsv0jwewlpbi1exsol8gq20 UNIQUE (code);


--
-- Name: authorization_memberships uktavq992uyggatfcbuyvbe9eec; Type: CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.authorization_memberships
    ADD CONSTRAINT uktavq992uyggatfcbuyvbe9eec UNIQUE (merchant_id, uuid);


--
-- Name: inventory_balances inventory_balances_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.inventory_balances
    ADD CONSTRAINT inventory_balances_pkey PRIMARY KEY (balance_id);


--
-- Name: inventory_movements inventory_movements_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.inventory_movements
    ADD CONSTRAINT inventory_movements_pkey PRIMARY KEY (movement_id);


--
-- Name: merchant_product_base_prices merchant_product_base_prices_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.merchant_product_base_prices
    ADD CONSTRAINT merchant_product_base_prices_pkey PRIMARY KEY (merchant_product_base_price_id);


--
-- Name: merchant_products merchant_products_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.merchant_products
    ADD CONSTRAINT merchant_products_pkey PRIMARY KEY (product_id);


--
-- Name: product_categories product_categories_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product_categories
    ADD CONSTRAINT product_categories_pkey PRIMARY KEY (category_id);


--
-- Name: product product_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product
    ADD CONSTRAINT product_pkey PRIMARY KEY (id);


--
-- Name: product_price_history product_price_history_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product_price_history
    ADD CONSTRAINT product_price_history_pkey PRIMARY KEY (price_history_id);


--
-- Name: product_price product_price_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product_price
    ADD CONSTRAINT product_price_pkey PRIMARY KEY (id);


--
-- Name: product_templates product_templates_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product_templates
    ADD CONSTRAINT product_templates_pkey PRIMARY KEY (template_id);


--
-- Name: product_variant product_variant_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

-- ALTER TABLE ONLY catalog_schema.product_variant
    -- ADD CONSTRAINT product_variant_pkey PRIMARY KEY (id);


--
-- Name: promotion_items promotion_items_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.promotion_items
    ADD CONSTRAINT promotion_items_pkey PRIMARY KEY (promotion_item_id);


--
-- Name: promotion_stores promotion_stores_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.promotion_stores
    ADD CONSTRAINT promotion_stores_pkey PRIMARY KEY (id);


--
-- Name: promotions promotions_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.promotions
    ADD CONSTRAINT promotions_pkey PRIMARY KEY (promotion_id);


--
-- Name: scheduled_product_pricings scheduled_product_pricings_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.scheduled_product_pricings
    ADD CONSTRAINT scheduled_product_pricings_pkey PRIMARY KEY (pricing_id);


--
-- Name: stock_daily_close_items stock_daily_close_items_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_daily_close_items
    ADD CONSTRAINT stock_daily_close_items_pkey PRIMARY KEY (close_item_id);


--
-- Name: stock_daily_close_movement_refs stock_daily_close_movement_refs_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_daily_close_movement_refs
    ADD CONSTRAINT stock_daily_close_movement_refs_pkey PRIMARY KEY (ref_id);


--
-- Name: stock_daily_closes stock_daily_closes_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_daily_closes
    ADD CONSTRAINT stock_daily_closes_pkey PRIMARY KEY (daily_close_id);


--
-- Name: stock_issue_items stock_issue_items_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_issue_items
    ADD CONSTRAINT stock_issue_items_pkey PRIMARY KEY (voucher_item_id);


--
-- Name: stock_issue_vouchers stock_issue_vouchers_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_issue_vouchers
    ADD CONSTRAINT stock_issue_vouchers_pkey PRIMARY KEY (voucher_id);


--
-- Name: stock_receipt_items stock_receipt_items_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_receipt_items
    ADD CONSTRAINT stock_receipt_items_pkey PRIMARY KEY (receipt_item_id);


--
-- Name: stock_receipts stock_receipts_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_receipts
    ADD CONSTRAINT stock_receipts_pkey PRIMARY KEY (receipt_id);


--
-- Name: stock_take_adjustment_items stock_take_adjustment_items_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_take_adjustment_items
    ADD CONSTRAINT stock_take_adjustment_items_pkey PRIMARY KEY (item_id);


--
-- Name: stock_take_adjustments stock_take_adjustments_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_take_adjustments
    ADD CONSTRAINT stock_take_adjustments_pkey PRIMARY KEY (adjustment_id);


--
-- Name: stock_transfer_items stock_transfer_items_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_transfer_items
    ADD CONSTRAINT stock_transfer_items_pkey PRIMARY KEY (transfer_item_id);


--
-- Name: stock_transfers stock_transfers_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_transfers
    ADD CONSTRAINT stock_transfers_pkey PRIMARY KEY (transfer_id);


--
-- Name: store_product_base_prices store_product_base_prices_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.store_product_base_prices
    ADD CONSTRAINT store_product_base_prices_pkey PRIMARY KEY (store_product_base_price_id);


--
-- Name: store_product store_product_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.store_product
    ADD CONSTRAINT store_product_pkey PRIMARY KEY (id);


--
-- Name: store_product_settings store_product_settings_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.store_product_settings
    ADD CONSTRAINT store_product_settings_pkey PRIMARY KEY (setting_id);


--
-- Name: system_product_base_prices system_product_base_prices_pkey; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.system_product_base_prices
    ADD CONSTRAINT system_product_base_prices_pkey PRIMARY KEY (system_product_base_price_id);


--
-- Name: merchant_product_base_prices uk1jjj67gfwebc1ydbjucmc9wxm; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.merchant_product_base_prices
    ADD CONSTRAINT uk1jjj67gfwebc1ydbjucmc9wxm UNIQUE (merchant_id, merchant_product_id);


--
-- Name: system_product_base_prices uk3v04pbf3fyb2x28lxcbv5eljo; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.system_product_base_prices
    ADD CONSTRAINT uk3v04pbf3fyb2x28lxcbv5eljo UNIQUE (product_id);


--
-- Name: store_product_settings uk5m4epmdpbc63k74byhycj2na5; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.store_product_settings
    ADD CONSTRAINT uk5m4epmdpbc63k74byhycj2na5 UNIQUE (store_id, product_id);


--
-- Name: stock_take_adjustments uk_adjustment_merchant_store_no; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_take_adjustments
    ADD CONSTRAINT uk_adjustment_merchant_store_no UNIQUE (merchant_id, store_id, adjustment_no);


--
-- Name: stock_daily_close_movement_refs uk_close_movement_ref; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_daily_close_movement_refs
    ADD CONSTRAINT uk_close_movement_ref UNIQUE (movement_id);


--
-- Name: stock_daily_closes uk_close_store_business_date; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_daily_closes
    ADD CONSTRAINT uk_close_store_business_date UNIQUE (store_id, business_date);


--
-- Name: stock_issue_vouchers uk_issue_merchant_store_no; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_issue_vouchers
    ADD CONSTRAINT uk_issue_merchant_store_no UNIQUE (merchant_id, store_id, voucher_no);


--
-- Name: inventory_movements uk_movement_idempotency_key; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.inventory_movements
    ADD CONSTRAINT uk_movement_idempotency_key UNIQUE (idempotency_key);


--
-- Name: stock_receipts uk_receipt_merchant_store_no; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_receipts
    ADD CONSTRAINT uk_receipt_merchant_store_no UNIQUE (merchant_id, store_id, receipt_no);


--
-- Name: inventory_balances uk_store_product_balance; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.inventory_balances
    ADD CONSTRAINT uk_store_product_balance UNIQUE (store_id, merchant_product_id);


--
-- Name: stock_transfers uk_transfer_merchant_no; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_transfers
    ADD CONSTRAINT uk_transfer_merchant_no UNIQUE (merchant_id, transfer_no);


--
-- Name: merchant_products uke9gmilb93gp2lwp3katidw1ia; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.merchant_products
    ADD CONSTRAINT uke9gmilb93gp2lwp3katidw1ia UNIQUE (merchant_id, barcode);


--
-- Name: promotion_stores ukhwjg2nj0qnkbr6abxwqwx7fx5; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.promotion_stores
    ADD CONSTRAINT ukhwjg2nj0qnkbr6abxwqwx7fx5 UNIQUE (promotion_id, store_id);


--
-- Name: product_categories ukiicdtf8i04gvjhn4hsqlqh8tl; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product_categories
    ADD CONSTRAINT ukiicdtf8i04gvjhn4hsqlqh8tl UNIQUE (scope, code);


--
-- Name: promotion_items ukjoc4rt7ca2ar6xdjty4oph5n1; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.promotion_items
    ADD CONSTRAINT ukjoc4rt7ca2ar6xdjty4oph5n1 UNIQUE (promotion_id, merchant_product_id);


--
-- Name: product_templates ukmaf0e22fiiv7biio95g8cjb5p; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product_templates
    ADD CONSTRAINT ukmaf0e22fiiv7biio95g8cjb5p UNIQUE (template_code);


--
-- Name: product_categories uknhfkvwpmu2c9qh9tps6s6g239; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.product_categories
    ADD CONSTRAINT uknhfkvwpmu2c9qh9tps6s6g239 UNIQUE (scope, merchant_id, code);


--
-- Name: merchant_products ukpv3d750mn1q2u2em0w1ayaxyc; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.merchant_products
    ADD CONSTRAINT ukpv3d750mn1q2u2em0w1ayaxyc UNIQUE (merchant_id, sku);


--
-- Name: store_product ukrr6mc798xf8oqa1utafwxidh2; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.store_product
    ADD CONSTRAINT ukrr6mc798xf8oqa1utafwxidh2 UNIQUE (merchant_id, store_id, variant_id);


--
-- Name: store_product_base_prices uks9yh54jc4r8vrjw6c7i5n50vt; Type: CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.store_product_base_prices
    ADD CONSTRAINT uks9yh54jc4r8vrjw6c7i5n50vt UNIQUE (merchant_id, store_id, merchant_product_id);


--
-- Name: business_activities business_activities_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.business_activities
    ADD CONSTRAINT business_activities_pkey PRIMARY KEY (activities_id);


--
-- Name: merchant_business_activities merchant_business_activities_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant_business_activities
    ADD CONSTRAINT merchant_business_activities_pkey PRIMARY KEY (id);


--
-- Name: merchant_membership merchant_membership_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant_membership
    ADD CONSTRAINT merchant_membership_pkey PRIMARY KEY (membership_id);


--
-- Name: merchant_outbox_events merchant_outbox_events_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant_outbox_events
    ADD CONSTRAINT merchant_outbox_events_pkey PRIMARY KEY (merchant_outbox_event_id);


--
-- Name: merchant merchant_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant
    ADD CONSTRAINT merchant_pkey PRIMARY KEY (merchant_id);


--
-- Name: staff_store_assigments staff_store_assigments_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.staff_store_assigments
    ADD CONSTRAINT staff_store_assigments_pkey PRIMARY KEY (assignment_id);


--
-- Name: staff_store_assignments staff_store_assignments_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.staff_store_assignments
    ADD CONSTRAINT staff_store_assignments_pkey PRIMARY KEY (assignment_id);


--
-- Name: staffing_request staffing_request_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.staffing_request
    ADD CONSTRAINT staffing_request_pkey PRIMARY KEY (staffing_request_id);


--
-- Name: store_business_activities store_business_activities_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.store_business_activities
    ADD CONSTRAINT store_business_activities_pkey PRIMARY KEY (store_id);


--
-- Name: stores stores_pkey; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.stores
    ADD CONSTRAINT stores_pkey PRIMARY KEY (stores_id);


--
-- Name: staff_store_assigments uk19g1jgg6d2353c9kqj656i1gf; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.staff_store_assigments
    ADD CONSTRAINT uk19g1jgg6d2353c9kqj656i1gf UNIQUE (store_id, membership_id, effective_from);


--
-- Name: stores uk2mfumrfe0rmehfmer8bxmgodr; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.stores
    ADD CONSTRAINT uk2mfumrfe0rmehfmer8bxmgodr UNIQUE (merchant_id, store_type);


--
-- Name: merchant uk67mqoku5dnrjh53wsya0nfbgw; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant
    ADD CONSTRAINT uk67mqoku5dnrjh53wsya0nfbgw UNIQUE (tax_code);


--
-- Name: business_activities uk8xyik65dgfr2pkonh27yrmyrh; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.business_activities
    ADD CONSTRAINT uk8xyik65dgfr2pkonh27yrmyrh UNIQUE (code);


--
-- Name: merchant_membership ukby2dlvy2tln6eb6iye6vutehv; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant_membership
    ADD CONSTRAINT ukby2dlvy2tln6eb6iye6vutehv UNIQUE (merchant_id, uuid);


--
-- Name: store_business_activities ukgtcp88ddbe8mlih8wwkmam9os; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.store_business_activities
    ADD CONSTRAINT ukgtcp88ddbe8mlih8wwkmam9os UNIQUE (store_id, activities_id);


--
-- Name: staff_store_assignments ukisdar9iosamb8b9bhn5rooelh; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.staff_store_assignments
    ADD CONSTRAINT ukisdar9iosamb8b9bhn5rooelh UNIQUE (store_id, membership_id, effective_from);


--
-- Name: merchant_outbox_events ukiybqv5b2asgbop7uosucrfct4; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant_outbox_events
    ADD CONSTRAINT ukiybqv5b2asgbop7uosucrfct4 UNIQUE (event_id);


--
-- Name: merchant_business_activities ukkr8qdre9jqbkbj0grm9k3ttqk; Type: CONSTRAINT; Schema: merchants_schema; Owner: vance
--

ALTER TABLE ONLY merchants_schema.merchant_business_activities
    ADD CONSTRAINT ukkr8qdre9jqbkbj0grm9k3ttqk UNIQUE (merchant_id, activities_id);


--
-- Name: idx_auth_decisions_decision_created; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_auth_decisions_decision_created ON authorization_schema.authorization_decisions USING btree (decision, created_at);


--
-- Name: idx_auth_decisions_membership_created; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_auth_decisions_membership_created ON authorization_schema.authorization_decisions USING btree (membership_id, created_at);


--
-- Name: idx_auth_decisions_merchant_created; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_auth_decisions_merchant_created ON authorization_schema.authorization_decisions USING btree (merchant_id, created_at);


--
-- Name: idx_auth_membership_stores_membership_store; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_auth_membership_stores_membership_store ON authorization_schema.authorization_membership_stores USING btree (membership_id, store_id);


--
-- Name: idx_auth_memberships_uuid_merchant; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_auth_memberships_uuid_merchant ON authorization_schema.authorization_memberships USING btree (uuid, merchant_id);


--
-- Name: idx_business_roles_merchant_status; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_business_roles_merchant_status ON authorization_schema.business_roles USING btree (merchant_id, status);


--
-- Name: idx_membership_roles_role_id; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_membership_roles_role_id ON authorization_schema.membership_roles USING btree (role_id);


--
-- Name: idx_role_permissions_role_id; Type: INDEX; Schema: authorization_schema; Owner: vance
--

CREATE INDEX idx_role_permissions_role_id ON authorization_schema.role_permissions USING btree (role_id);


--
-- Name: idx_adjustment_item_adjustment; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_adjustment_item_adjustment ON catalog_schema.stock_take_adjustment_items USING btree (adjustment_id);


--
-- Name: idx_adjustment_item_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_adjustment_item_product ON catalog_schema.stock_take_adjustment_items USING btree (merchant_product_id);


--
-- Name: idx_adjustment_merchant_store; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_adjustment_merchant_store ON catalog_schema.stock_take_adjustments USING btree (merchant_id, store_id);


--
-- Name: idx_adjustment_status; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_adjustment_status ON catalog_schema.stock_take_adjustments USING btree (status);


--
-- Name: idx_balance_merchant_store; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_balance_merchant_store ON catalog_schema.inventory_balances USING btree (merchant_id, store_id);


--
-- Name: idx_balance_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_balance_product ON catalog_schema.inventory_balances USING btree (merchant_product_id);


--
-- Name: idx_close_merchant_store; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_close_merchant_store ON catalog_schema.stock_daily_closes USING btree (merchant_id, store_id);


--
-- Name: idx_close_movement_ref_close; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_close_movement_ref_close ON catalog_schema.stock_daily_close_movement_refs USING btree (daily_close_id);


--
-- Name: idx_close_status; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_close_status ON catalog_schema.stock_daily_closes USING btree (status);


--
-- Name: idx_daily_close_item_close; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_daily_close_item_close ON catalog_schema.stock_daily_close_items USING btree (daily_close_id);


--
-- Name: idx_daily_close_item_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_daily_close_item_product ON catalog_schema.stock_daily_close_items USING btree (merchant_product_id);


--
-- Name: idx_issue_item_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_issue_item_product ON catalog_schema.stock_issue_items USING btree (merchant_product_id);


--
-- Name: idx_issue_item_voucher; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_issue_item_voucher ON catalog_schema.stock_issue_items USING btree (voucher_id);


--
-- Name: idx_issue_merchant_store; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_issue_merchant_store ON catalog_schema.stock_issue_vouchers USING btree (merchant_id, store_id);


--
-- Name: idx_issue_status; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_issue_status ON catalog_schema.stock_issue_vouchers USING btree (status);


--
-- Name: idx_movement_merchant_store_date; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_movement_merchant_store_date ON catalog_schema.inventory_movements USING btree (merchant_id, store_id, occurred_at);


--
-- Name: idx_movement_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_movement_product ON catalog_schema.inventory_movements USING btree (merchant_product_id);


--
-- Name: idx_movement_source; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_movement_source ON catalog_schema.inventory_movements USING btree (source_type, source_id);


--
-- Name: idx_price_history_created; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_price_history_created ON catalog_schema.product_price_history USING btree (created_at);


--
-- Name: idx_price_history_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_price_history_product ON catalog_schema.product_price_history USING btree (merchant_id, merchant_product_id);


--
-- Name: idx_promotions_merchant_status; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_promotions_merchant_status ON catalog_schema.promotions USING btree (merchant_id, status);


--
-- Name: idx_promotions_time; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_promotions_time ON catalog_schema.promotions USING btree (starts_at, ends_at);


--
-- Name: idx_receipt_item_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_receipt_item_product ON catalog_schema.stock_receipt_items USING btree (merchant_product_id);


--
-- Name: idx_receipt_item_receipt; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_receipt_item_receipt ON catalog_schema.stock_receipt_items USING btree (receipt_id);


--
-- Name: idx_receipt_merchant_store; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_receipt_merchant_store ON catalog_schema.stock_receipts USING btree (merchant_id, store_id);


--
-- Name: idx_receipt_status; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_receipt_status ON catalog_schema.stock_receipts USING btree (status);


--
-- Name: idx_scheduled_pricing_lookup; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_scheduled_pricing_lookup ON catalog_schema.scheduled_product_pricings USING btree (merchant_id, merchant_product_id, status);


--
-- Name: idx_scheduled_pricing_time; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_scheduled_pricing_time ON catalog_schema.scheduled_product_pricings USING btree (starts_at, ends_at);


--
-- Name: idx_transfer_item_product; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_transfer_item_product ON catalog_schema.stock_transfer_items USING btree (merchant_product_id);


--
-- Name: idx_transfer_item_transfer; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_transfer_item_transfer ON catalog_schema.stock_transfer_items USING btree (transfer_id);


--
-- Name: idx_transfer_merchant_from_store; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_transfer_merchant_from_store ON catalog_schema.stock_transfers USING btree (merchant_id, from_store_id);


--
-- Name: idx_transfer_merchant_to_store; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_transfer_merchant_to_store ON catalog_schema.stock_transfers USING btree (merchant_id, to_store_id);


--
-- Name: idx_transfer_status; Type: INDEX; Schema: catalog_schema; Owner: vance
--

CREATE INDEX idx_transfer_status ON catalog_schema.stock_transfers USING btree (status);


--
-- Name: idx_stores_merchant_storetype; Type: INDEX; Schema: merchants_schema; Owner: vance
--

CREATE INDEX idx_stores_merchant_storetype ON merchants_schema.stores USING btree (merchant_id, store_type);


--
-- Name: membership_roles fk_membership_roles_membership; Type: FK CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.membership_roles
    ADD CONSTRAINT fk_membership_roles_membership FOREIGN KEY (membership_id) REFERENCES authorization_schema.authorization_memberships(membership_id);


--
-- Name: membership_roles fk_membership_roles_role; Type: FK CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.membership_roles
    ADD CONSTRAINT fk_membership_roles_role FOREIGN KEY (role_id) REFERENCES authorization_schema.business_roles(role_id);


--
-- Name: role_permissions fk_role_permissions_permission; Type: FK CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.role_permissions
    ADD CONSTRAINT fk_role_permissions_permission FOREIGN KEY (permission_id) REFERENCES authorization_schema.permissions(permission_id);


--
-- Name: role_permissions fk_role_permissions_role; Type: FK CONSTRAINT; Schema: authorization_schema; Owner: vance
--

ALTER TABLE ONLY authorization_schema.role_permissions
    ADD CONSTRAINT fk_role_permissions_role FOREIGN KEY (role_id) REFERENCES authorization_schema.business_roles(role_id);


--
-- Name: stock_daily_close_items fk1h62sp7de54vra93r8vnu46s8; Type: FK CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_daily_close_items
    ADD CONSTRAINT fk1h62sp7de54vra93r8vnu46s8 FOREIGN KEY (daily_close_id) REFERENCES catalog_schema.stock_daily_closes(daily_close_id);


--
-- Name: stock_daily_close_movement_refs fk801gxugp0aw3cturmrlm94lr; Type: FK CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_daily_close_movement_refs
    ADD CONSTRAINT fk801gxugp0aw3cturmrlm94lr FOREIGN KEY (daily_close_id) REFERENCES catalog_schema.stock_daily_closes(daily_close_id);


--
-- Name: stock_receipt_items fk93ji4yxwybgvmm6fae3ddx8fu; Type: FK CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_receipt_items
    ADD CONSTRAINT fk93ji4yxwybgvmm6fae3ddx8fu FOREIGN KEY (receipt_id) REFERENCES catalog_schema.stock_receipts(receipt_id);


--
-- Name: stock_take_adjustment_items fkdqlufpdyot11rjdtr5bgf1clh; Type: FK CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_take_adjustment_items
    ADD CONSTRAINT fkdqlufpdyot11rjdtr5bgf1clh FOREIGN KEY (adjustment_id) REFERENCES catalog_schema.stock_take_adjustments(adjustment_id);


--
-- Name: stock_transfer_items fkertcckucd49nmw8ley2j5pxmh; Type: FK CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_transfer_items
    ADD CONSTRAINT fkertcckucd49nmw8ley2j5pxmh FOREIGN KEY (transfer_id) REFERENCES catalog_schema.stock_transfers(transfer_id);


--
-- Name: stock_issue_items fknrp3p4eqjbddk1ami0r73rv5o; Type: FK CONSTRAINT; Schema: catalog_schema; Owner: vance
--

ALTER TABLE ONLY catalog_schema.stock_issue_items
    ADD CONSTRAINT fknrp3p4eqjbddk1ami0r73rv5o FOREIGN KEY (voucher_id) REFERENCES catalog_schema.stock_issue_vouchers(voucher_id);


--
-- PostgreSQL database dump complete
--


