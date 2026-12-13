-- ============================================================================
-- V3_0__create_finance_schema.sql
-- Create finance_schema and tables for PosAdvance Finance & PayOS Integration
-- Resolves schema casing to lowercase 'finance_schema' based on PostgreSQL
-- unquoted identifier resolution standards.
-- ============================================================================

CREATE SCHEMA IF NOT EXISTS finance_schema;

--
-- Table: merchant_bank_accounts
--
CREATE TABLE finance_schema.merchant_bank_accounts (
    id uuid NOT NULL,
    store_id character varying(255) NOT NULL,
    bank_code character varying(50) NOT NULL,
    bank_account_number character varying(50) NOT NULL,
    bank_account_name character varying(255) NOT NULL,
    payos_client_id text,
    payos_api_key text,
    payos_checksum_key text,
    status character varying(50) NOT NULL DEFAULT 'UNLINKED',
    CONSTRAINT merchant_bank_accounts_pkey PRIMARY KEY (id),
    CONSTRAINT uk_merchant_bank_accounts_store UNIQUE (store_id)
);

--
-- Table: payment_transactions
--
CREATE TABLE finance_schema.payment_transactions (
    id uuid NOT NULL,
    store_id character varying(255) NOT NULL,
    order_id character varying(255) NOT NULL,
    payos_order_code bigint,
    amount numeric(19,4) NOT NULL,
    payment_method character varying(50),
    status character varying(50) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT payment_transactions_pkey PRIMARY KEY (id),
    CONSTRAINT uk_payment_transactions_payos_code UNIQUE (payos_order_code)
);

--
-- Table: monthly_tax_reports
--
CREATE TABLE finance_schema.monthly_tax_reports (
    id uuid NOT NULL,
    store_id character varying(255) NOT NULL,
    month_year character varying(7) NOT NULL,
    total_revenue numeric(19,4) NOT NULL,
    tax_amount numeric(19,4) NOT NULL,
    pdf_file_url text,
    status character varying(50) NOT NULL,
    CONSTRAINT monthly_tax_reports_pkey PRIMARY KEY (id),
    CONSTRAINT uk_monthly_tax_reports_store_month UNIQUE (store_id, month_year)
);

--
-- Indexes for query optimization
--
CREATE INDEX idx_merchant_bank_accounts_store ON finance_schema.merchant_bank_accounts USING btree (store_id);
CREATE INDEX idx_payment_transactions_store_order ON finance_schema.payment_transactions USING btree (store_id, order_id);
CREATE INDEX idx_payment_transactions_status ON finance_schema.payment_transactions USING btree (status);
CREATE INDEX idx_payment_transactions_created_at ON finance_schema.payment_transactions USING btree (created_at);
CREATE INDEX idx_monthly_tax_reports_store_month ON finance_schema.monthly_tax_reports USING btree (store_id, month_year);
