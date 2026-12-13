-- Forward-only. AUTHORED NOT RUN. No historical attribution or payment changes/backfill.
ALTER TABLE order_schema.orders ADD COLUMN cashier_keycloak_user_id varchar(128);
ALTER TABLE order_schema.orders ADD COLUMN currency_code varchar(3);
ALTER TABLE merchants_schema.stores ADD COLUMN time_zone_id varchar(64);
CREATE FUNCTION merchants_schema.protect_store_time_zone() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF OLD.time_zone_id IS NOT NULL AND NEW.time_zone_id IS DISTINCT FROM OLD.time_zone_id THEN
   RAISE EXCEPTION 'Store timezone change requires a reviewed business-day cutover' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END; $$;
CREATE TRIGGER configured_store_zone BEFORE UPDATE ON merchants_schema.stores FOR EACH ROW EXECUTE FUNCTION merchants_schema.protect_store_time_zone();
CREATE TABLE finance_schema.cash_shift_guards (
 merchant_id varchar(64) NOT NULL, store_id varchar(64) NOT NULL, cashier_id varchar(128) NOT NULL,
 PRIMARY KEY(merchant_id,store_id,cashier_id)
);
CREATE TABLE finance_schema.cash_receipt_evidence (
 id uuid PRIMARY KEY, payment_id uuid NOT NULL UNIQUE, order_id varchar(64) NOT NULL,
 merchant_id varchar(64) NOT NULL,store_id varchar(64) NOT NULL,cashier_id varchar(128),
 amount numeric(19,4) NOT NULL CHECK(amount>=0), currency_code varchar(3), occurred_at timestamptz NOT NULL,
 requires_review boolean NOT NULL DEFAULT false,review_reason varchar(64) NOT NULL
);
CREATE INDEX cash_receipt_cashier_time ON finance_schema.cash_receipt_evidence(merchant_id,store_id,cashier_id,occurred_at);
CREATE TABLE finance_schema.cash_shifts (
 id uuid PRIMARY KEY,merchant_id varchar(64) NOT NULL,store_id varchar(64) NOT NULL,cashier_id varchar(128) NOT NULL,
 business_date date NOT NULL, zone_id varchar(64) NOT NULL, period_start timestamptz NOT NULL,period_end timestamptz NOT NULL,
 status varchar(16) NOT NULL CHECK(status IN ('OPEN','LOCKED')), revision bigint NOT NULL DEFAULT 0,
 snapshot jsonb NOT NULL, evidence_hash varchar(64) NOT NULL, expected numeric(19,4) NOT NULL CHECK(expected>=0),
 counted numeric(19,4) CHECK(counted>=0), variance numeric(19,4),count_reason varchar(1000),
 opened_at timestamptz NOT NULL,closed_at timestamptz,close_key uuid,
 CHECK(period_start<period_end),CHECK(status<>'LOCKED' OR (closed_at IS NOT NULL AND counted IS NOT NULL AND close_key IS NOT NULL)),
 CHECK((counted IS NULL AND variance IS NULL) OR (counted IS NOT NULL AND variance IS NOT NULL AND variance=counted-expected))
);
CREATE UNIQUE INDEX one_cashier_shift_per_store_day ON finance_schema.cash_shifts(merchant_id,store_id,cashier_id,business_date);
CREATE TABLE finance_schema.cash_shift_allocations (
 receipt_id uuid PRIMARY KEY REFERENCES finance_schema.cash_receipt_evidence(id),shift_id uuid NOT NULL REFERENCES finance_schema.cash_shifts(id)
);
CREATE TABLE finance_schema.cash_shift_reviews (
 id uuid PRIMARY KEY,shift_id uuid NOT NULL REFERENCES finance_schema.cash_shifts(id),merchant_id varchar(64) NOT NULL,
 actor_id varchar(128) NOT NULL,decision varchar(32) NOT NULL CHECK(decision IN ('APPROVE_VARIANCE','REQUEST_RECONCILIATION')),
 reason varchar(1000) NOT NULL,shift_revision bigint NOT NULL,created_at timestamptz NOT NULL
);
CREATE TABLE finance_schema.cash_shift_uploads (
 shift_id uuid NOT NULL REFERENCES finance_schema.cash_shifts(id),file_hash varchar(64) NOT NULL,actor_id varchar(128) NOT NULL,
 created_at timestamptz NOT NULL,template_usage_id uuid,content bytea CHECK(content IS NULL OR octet_length(content)<=262144),PRIMARY KEY(shift_id,file_hash)
);
CREATE FUNCTION finance_schema.protect_cash_shift_evidence() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_TABLE_NAME='cash_shifts' THEN
   IF TG_OP='UPDATE' THEN
     IF OLD.status='OPEN' THEN RETURN NEW; END IF;
   END IF;
 END IF;
 RAISE EXCEPTION 'Cash shift evidence is immutable' USING ERRCODE='23514';
END; $$;
CREATE TRIGGER locked_cash_shift BEFORE UPDATE OR DELETE ON finance_schema.cash_shifts FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER append_only_cash_reviews BEFORE UPDATE OR DELETE ON finance_schema.cash_shift_reviews FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER append_only_cash_receipts BEFORE UPDATE OR DELETE ON finance_schema.cash_receipt_evidence FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER append_only_cash_allocations BEFORE UPDATE OR DELETE ON finance_schema.cash_shift_allocations FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER append_only_cash_uploads BEFORE UPDATE OR DELETE ON finance_schema.cash_shift_uploads FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_cash_shifts BEFORE TRUNCATE ON finance_schema.cash_shifts FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_cash_reviews BEFORE TRUNCATE ON finance_schema.cash_shift_reviews FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_cash_receipts BEFORE TRUNCATE ON finance_schema.cash_receipt_evidence FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_cash_allocations BEFORE TRUNCATE ON finance_schema.cash_shift_allocations FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_cash_uploads BEFORE TRUNCATE ON finance_schema.cash_shift_uploads FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
