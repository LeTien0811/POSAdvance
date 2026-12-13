-- PROPOSAL / NOT EXECUTED. No default float, historical backfill or role grants.
ALTER TABLE finance_schema.cash_shifts ADD COLUMN cash_breakdown jsonb;
ALTER TABLE finance_schema.cash_shifts ADD CONSTRAINT cash_shift_scope_unique UNIQUE(id,merchant_id,store_id,cashier_id);
ALTER TABLE order_schema.return_cases ADD COLUMN refund_shift_id uuid,
 ADD COLUMN disbursement_block_reason varchar(255);

CREATE TABLE finance_schema.cash_float_setting_guards (
 merchant_id varchar(64) NOT NULL, store_id varchar(64) NOT NULL, PRIMARY KEY(merchant_id,store_id)
);
CREATE TABLE finance_schema.cash_float_default_versions (
 merchant_id varchar(64) NOT NULL, store_id varchar(64) NOT NULL, revision bigint NOT NULL CHECK(revision>0),
 amount numeric(19,4) NOT NULL CHECK(amount>0),currency_code varchar(3) NOT NULL CHECK(currency_code ~ '^[A-Z]{3}$'),
 actor_membership_id varchar(128) NOT NULL,configured_at timestamptz NOT NULL,
 PRIMARY KEY(merchant_id,store_id,revision)
);
CREATE TABLE finance_schema.cash_shift_funding_proposals (
 id uuid PRIMARY KEY,shift_id uuid NOT NULL,merchant_id varchar(64) NOT NULL,store_id varchar(64) NOT NULL,cashier_id varchar(128) NOT NULL,
 kind varchar(32) NOT NULL CHECK(kind IN ('OPENING_FLOAT','CASH_IN')),amount numeric(19,4) NOT NULL CHECK(amount>0),
 currency_code varchar(3) NOT NULL CHECK(currency_code ~ '^[A-Z]{3}$'),giver_id varchar(128) NOT NULL,giver_membership_id varchar(128) NOT NULL,
 source_key varchar(64) NOT NULL,note varchar(1000) NOT NULL CHECK(length(trim(note))>0),proposed_at timestamptz NOT NULL,
 UNIQUE(shift_id,source_key),FOREIGN KEY(shift_id,merchant_id,store_id,cashier_id) REFERENCES finance_schema.cash_shifts(id,merchant_id,store_id,cashier_id)
);
CREATE UNIQUE INDEX one_opening_float_proposal ON finance_schema.cash_shift_funding_proposals(shift_id) WHERE kind='OPENING_FLOAT';
CREATE TABLE finance_schema.cash_refund_transactions (
 id uuid PRIMARY KEY,return_case_id uuid NOT NULL UNIQUE,order_id varchar(64) NOT NULL,merchant_id varchar(64) NOT NULL,
 store_id varchar(64) NOT NULL,shift_id uuid NOT NULL,cashier_id varchar(128) NOT NULL,
 original_payment_id uuid NOT NULL REFERENCES finance_schema.payment_transactions(id),
 amount numeric(19,4) NOT NULL CHECK(amount>0),currency_code varchar(3) NOT NULL CHECK(currency_code ~ '^[A-Z]{3}$'),
 actor_membership_id varchar(128) NOT NULL,confirmed_at timestamptz NOT NULL,
 FOREIGN KEY(shift_id,merchant_id,store_id,cashier_id) REFERENCES finance_schema.cash_shifts(id,merchant_id,store_id,cashier_id)
);
CREATE INDEX refunds_original_payment ON finance_schema.cash_refund_transactions(original_payment_id);
CREATE TABLE finance_schema.cash_shift_cash_entries (
 id uuid PRIMARY KEY,shift_id uuid NOT NULL,merchant_id varchar(64) NOT NULL,store_id varchar(64) NOT NULL,cashier_id varchar(128) NOT NULL,
 kind varchar(32) NOT NULL CHECK(kind IN ('OPENING_FLOAT','CASH_IN','REFUND_CASH_OUT')),
 amount numeric(19,4) NOT NULL CHECK(amount>0),currency_code varchar(3) NOT NULL CHECK(currency_code ~ '^[A-Z]{3}$'),
 giver_id varchar(128) NOT NULL,recipient_id varchar(128),actor_membership_id varchar(128) NOT NULL,confirmed_at timestamptz NOT NULL,
 refund_transaction_id uuid UNIQUE REFERENCES finance_schema.cash_refund_transactions(id),source_key varchar(128) NOT NULL,note varchar(1000) NOT NULL,
 UNIQUE(shift_id,source_key),FOREIGN KEY(shift_id,merchant_id,store_id,cashier_id) REFERENCES finance_schema.cash_shifts(id,merchant_id,store_id,cashier_id),
 CHECK((kind='REFUND_CASH_OUT')=(refund_transaction_id IS NOT NULL)),
 CHECK(kind='REFUND_CASH_OUT' OR recipient_id=cashier_id)
);
CREATE UNIQUE INDEX one_opening_float_receipt ON finance_schema.cash_shift_cash_entries(shift_id) WHERE kind='OPENING_FLOAT';

CREATE FUNCTION finance_schema.require_open_cash_shift() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE actual_status varchar;
BEGIN
 PERFORM 1 FROM finance_schema.cash_shift_guards WHERE merchant_id=NEW.merchant_id AND store_id=NEW.store_id AND cashier_id=NEW.cashier_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'cashier guard missing'; END IF;
 SELECT status INTO actual_status FROM finance_schema.cash_shifts WHERE id=NEW.shift_id AND merchant_id=NEW.merchant_id AND store_id=NEW.store_id AND cashier_id=NEW.cashier_id FOR UPDATE;
 IF actual_status IS DISTINCT FROM 'OPEN' THEN RAISE EXCEPTION 'cash shift is not OPEN'; END IF;
 RETURN NEW;
END; $$;
CREATE TRIGGER open_shift_funding BEFORE INSERT ON finance_schema.cash_shift_funding_proposals FOR EACH ROW EXECUTE FUNCTION finance_schema.require_open_cash_shift();
CREATE TRIGGER open_shift_refund BEFORE INSERT ON finance_schema.cash_refund_transactions FOR EACH ROW EXECUTE FUNCTION finance_schema.require_open_cash_shift();
CREATE TRIGGER open_shift_cash_entry BEFORE INSERT ON finance_schema.cash_shift_cash_entries FOR EACH ROW EXECUTE FUNCTION finance_schema.require_open_cash_shift();

CREATE FUNCTION finance_schema.verify_cash_entry_source() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.kind='REFUND_CASH_OUT' THEN
  IF NOT EXISTS(SELECT 1 FROM finance_schema.cash_refund_transactions r WHERE r.id=NEW.refund_transaction_id AND r.shift_id=NEW.shift_id AND r.amount=NEW.amount AND r.currency_code=NEW.currency_code AND r.actor_membership_id=NEW.actor_membership_id AND NEW.source_key='REFUND:'||r.return_case_id::text) THEN RAISE EXCEPTION 'refund evidence mismatch'; END IF;
 ELSE
  IF NOT EXISTS(SELECT 1 FROM finance_schema.cash_shift_funding_proposals f WHERE f.shift_id=NEW.shift_id AND NEW.source_key='FUND:'||f.id::text AND f.kind=NEW.kind AND f.amount=NEW.amount AND f.currency_code=NEW.currency_code AND f.giver_id=NEW.giver_id AND f.cashier_id=NEW.recipient_id AND f.proposed_at<=NEW.confirmed_at) THEN RAISE EXCEPTION 'funding handover mismatch'; END IF;
 END IF;
 RETURN NEW;
END; $$;
CREATE TRIGGER verify_cash_source BEFORE INSERT ON finance_schema.cash_shift_cash_entries FOR EACH ROW EXECUTE FUNCTION finance_schema.verify_cash_entry_source();
CREATE FUNCTION finance_schema.require_refund_cash_out() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM finance_schema.cash_shift_cash_entries e WHERE e.refund_transaction_id=NEW.id AND e.kind='REFUND_CASH_OUT' AND e.amount=NEW.amount AND e.shift_id=NEW.shift_id AND e.currency_code=NEW.currency_code) THEN RAISE EXCEPTION 'refund requires matching cash out in same transaction'; END IF;
 RETURN NEW;
END; $$;
CREATE CONSTRAINT TRIGGER refund_has_cash_out AFTER INSERT ON finance_schema.cash_refund_transactions DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION finance_schema.require_refund_cash_out();

CREATE TRIGGER immutable_funding BEFORE UPDATE OR DELETE ON finance_schema.cash_shift_funding_proposals FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER immutable_cash_entries BEFORE UPDATE OR DELETE ON finance_schema.cash_shift_cash_entries FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER immutable_cash_refunds BEFORE UPDATE OR DELETE ON finance_schema.cash_refund_transactions FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER immutable_float_versions BEFORE UPDATE OR DELETE ON finance_schema.cash_float_default_versions FOR EACH ROW EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_funding BEFORE TRUNCATE ON finance_schema.cash_shift_funding_proposals FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_entries BEFORE TRUNCATE ON finance_schema.cash_shift_cash_entries FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_refunds BEFORE TRUNCATE ON finance_schema.cash_refund_transactions FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();
CREATE TRIGGER no_truncate_float_versions BEFORE TRUNCATE ON finance_schema.cash_float_default_versions FOR EACH STATEMENT EXECUTE FUNCTION finance_schema.protect_cash_shift_evidence();

INSERT INTO authorization_schema.permissions(permission_id,code,resource,action,description,service_code,status,created_at,updated_at) VALUES
 ('contract-cash_shift_fund','CASH_SHIFT_FUND','CASH_SHIFT','FUND','Document cash float handover and cash-in','POSADVANCE','ACTIVE',now(),now()),
 ('contract-cash_shift_float_configure','CASH_SHIFT_FLOAT_CONFIGURE','CASH_SHIFT','FLOAT_CONFIGURE','Version Store cash float defaults; never book funds','POSADVANCE','ACTIVE',now(),now())
ON CONFLICT(code) DO NOTHING;
-- Explicitly no role/membership grants. Runtime flag stays OFF until reviewed migration and scoped rollout.
