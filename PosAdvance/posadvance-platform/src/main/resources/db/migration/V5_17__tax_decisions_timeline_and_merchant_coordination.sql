-- Forward-only compatibility migration. V5.16 bytes are preserved (global non-application cannot be proved).
-- No historical profile/Order/Payment/rule backfill or implicit approval. Coordinated timeline is opt-in via decisions.
-- Rollout requires all Tax readers/writers on the new protocol; no mixed-version deployment.
CREATE TABLE accounting_schema.tax_merchant_guards (
    merchant_id varchar(50) PRIMARY KEY CHECK (btrim(merchant_id)<>''),
    revision bigint NOT NULL DEFAULT 0 CHECK (revision>=0)
);
CREATE TABLE accounting_schema.tax_profile_decision_events (
    event_id varchar(36) PRIMARY KEY,
    merchant_id varchar(50) NOT NULL REFERENCES accounting_schema.tax_merchant_guards(merchant_id),
    revision bigint NOT NULL CHECK (revision>0),
    action varchar(20) NOT NULL CHECK (action IN ('SUBMIT','APPROVE','REJECT','SUPERSEDE','REVOKE')),
    profile_version_id varchar(64) NOT NULL,
    replaces_version_id varchar(64),
    actor_user_id varchar(255) NOT NULL CHECK (btrim(actor_user_id)<>''),
    actor_membership_id varchar(255) NOT NULL CHECK (btrim(actor_membership_id)<>''),
    authorization_evidence jsonb NOT NULL CHECK (jsonb_typeof(authorization_evidence)='object'),
    owner_self_approval boolean NOT NULL,
    content_hash varchar(64) NOT NULL CHECK (content_hash ~ '^[a-f0-9]{64}$'),
    request_hash varchar(64) NOT NULL CHECK (request_hash ~ '^[a-f0-9]{64}$'),
    reason varchar(1000) NOT NULL CHECK (btrim(reason)<>''),
    evidence text NOT NULL CHECK (btrim(evidence)<>''), legal_reference text,
    effective_at timestamptz(6) NOT NULL, recorded_at timestamptz(6) NOT NULL,
    idempotency_key varchar(36) NOT NULL, correlation_id varchar(36) NOT NULL,
    before_timeline jsonb NOT NULL CHECK (jsonb_typeof(before_timeline)='array'),
    after_timeline jsonb NOT NULL CHECK (jsonb_typeof(after_timeline)='array'),
    UNIQUE(merchant_id,event_id), UNIQUE(merchant_id,revision), UNIQUE(merchant_id,idempotency_key),
    FOREIGN KEY(profile_version_id,merchant_id) REFERENCES accounting_schema.taxpayer_profile_versions(profile_version_id,merchant_id),
    FOREIGN KEY(replaces_version_id,merchant_id) REFERENCES accounting_schema.taxpayer_profile_versions(profile_version_id,merchant_id)
);
CREATE INDEX idx_tax_decisions_recorded ON accounting_schema.tax_profile_decision_events(merchant_id,recorded_at DESC,revision DESC);
CREATE TRIGGER immutable_tax_decisions BEFORE UPDATE OR DELETE OR TRUNCATE ON accounting_schema.tax_profile_decision_events
    FOR EACH STATEMENT EXECUTE FUNCTION accounting_schema.reject_tax_evidence_mutation();

CREATE TABLE accounting_schema.tax_profile_effective_timeline (
    merchant_id varchar(50) NOT NULL REFERENCES accounting_schema.tax_merchant_guards(merchant_id),
    profile_version_id varchar(64) NOT NULL,
    effective_from timestamptz(6) NOT NULL, effective_to timestamptz(6),
    decision_event_id varchar(36) NOT NULL,
    PRIMARY KEY(merchant_id,effective_from),
    CHECK (effective_to IS NULL OR effective_to>effective_from),
    FOREIGN KEY(profile_version_id,merchant_id) REFERENCES accounting_schema.taxpayer_profile_versions(profile_version_id,merchant_id),
    FOREIGN KEY(merchant_id,decision_event_id) REFERENCES accounting_schema.tax_profile_decision_events(merchant_id,event_id),
    EXCLUDE USING gist (merchant_id WITH =,tstzrange(effective_from,effective_to,'[)') WITH &&)
);
-- Remove operational approval exclusivity from immutable version content; do NOT rewrite any version.
DO $$ DECLARE c record; BEGIN
    FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='accounting_schema.taxpayer_profile_versions'::regclass AND contype='x'
    LOOP EXECUTE format('ALTER TABLE accounting_schema.taxpayer_profile_versions DROP CONSTRAINT %I',c.conname); END LOOP;
END $$;

CREATE FUNCTION accounting_schema.tax_timeline_json(tenant varchar) RETURNS jsonb LANGUAGE sql STABLE AS $$
    SELECT coalesce(jsonb_agg(jsonb_build_object('version',profile_version_id,
        'from',(extract(epoch FROM effective_from)*1000000)::bigint,
        'to',CASE WHEN effective_to IS NULL THEN NULL ELSE (extract(epoch FROM effective_to)*1000000)::bigint END,
        'decision',decision_event_id) ORDER BY effective_from,profile_version_id,decision_event_id),'[]'::jsonb)
    FROM accounting_schema.tax_profile_effective_timeline WHERE merchant_id=tenant;
$$;
CREATE FUNCTION accounting_schema.verify_tax_projection() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE tenant varchar; head record; guard_revision bigint; prior jsonb; author varchar;
BEGIN
    tenant := CASE WHEN TG_OP='DELETE' THEN OLD.merchant_id ELSE NEW.merchant_id END;
    SELECT revision INTO guard_revision FROM accounting_schema.tax_merchant_guards WHERE merchant_id=tenant;
    SELECT * INTO head FROM accounting_schema.tax_profile_decision_events WHERE merchant_id=tenant ORDER BY revision DESC LIMIT 1;
    IF NOT FOUND THEN
        IF guard_revision<>0 OR accounting_schema.tax_timeline_json(tenant)<>'[]'::jsonb THEN
            RAISE EXCEPTION 'Tax projection lacks decision evidence' USING ERRCODE='23514';
        END IF;
    ELSE
        IF guard_revision<>head.revision OR accounting_schema.tax_timeline_json(tenant)<>head.after_timeline THEN
            RAISE EXCEPTION 'Tax decision, projection and guard revision must commit together' USING ERRCODE='23514';
        END IF;
    END IF;
    IF TG_TABLE_NAME='tax_profile_decision_events' THEN
        SELECT after_timeline INTO prior FROM accounting_schema.tax_profile_decision_events WHERE merchant_id=tenant AND revision=NEW.revision-1;
        IF NEW.before_timeline<>coalesce(prior,'[]'::jsonb) OR (NEW.revision>1 AND prior IS NULL) THEN
            RAISE EXCEPTION 'Tax decision history chain is inconsistent' USING ERRCODE='23514';
        END IF;
        SELECT changed_by INTO author FROM accounting_schema.taxpayer_profile_versions WHERE merchant_id=tenant AND profile_version_id=NEW.profile_version_id;
        IF NEW.action IN ('APPROVE','SUPERSEDE') AND author=NEW.actor_user_id AND
            (NOT NEW.owner_self_approval OR NEW.authorization_evidence->>'membershipType' IS DISTINCT FROM 'MERCHANT_OWNER') THEN
            RAISE EXCEPTION 'Self approval requires confirmed backend Owner authority' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER verify_tax_event_projection AFTER INSERT ON accounting_schema.tax_profile_decision_events
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION accounting_schema.verify_tax_projection();
CREATE CONSTRAINT TRIGGER verify_tax_timeline_projection AFTER INSERT OR UPDATE OR DELETE ON accounting_schema.tax_profile_effective_timeline
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION accounting_schema.verify_tax_projection();
CREATE CONSTRAINT TRIGGER verify_tax_guard_projection AFTER INSERT OR UPDATE ON accounting_schema.tax_merchant_guards
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION accounting_schema.verify_tax_projection();

CREATE TABLE accounting_schema.tax_local_write_assertions (
    assertion_id varchar(36) PRIMARY KEY,
    merchant_id varchar(50) NOT NULL REFERENCES accounting_schema.tax_merchant_guards(merchant_id),
    profile_version_id varchar(64) NOT NULL,
    expected_revision bigint NOT NULL,
    tax_point_at timestamptz(6) NOT NULL, transaction_deadline timestamptz(6) NOT NULL,
    correlation_id varchar(36) NOT NULL,
    FOREIGN KEY(profile_version_id,merchant_id) REFERENCES accounting_schema.taxpayer_profile_versions(profile_version_id,merchant_id)
);
CREATE FUNCTION accounting_schema.verify_tax_local_write() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE now_at timestamptz := clock_timestamp(); current_revision bigint;
BEGIN
    SELECT revision INTO current_revision FROM accounting_schema.tax_merchant_guards WHERE merchant_id=NEW.merchant_id FOR UPDATE;
    IF now_at>=NEW.transaction_deadline OR current_revision<>NEW.expected_revision OR
        NOT EXISTS(SELECT 1 FROM accounting_schema.tax_profile_effective_timeline WHERE merchant_id=NEW.merchant_id
            AND profile_version_id=NEW.profile_version_id AND effective_from<=NEW.tax_point_at
            AND (effective_to IS NULL OR NEW.tax_point_at<effective_to)) OR
        NOT EXISTS(SELECT 1 FROM accounting_schema.tax_profile_effective_timeline WHERE merchant_id=NEW.merchant_id
            AND profile_version_id=NEW.profile_version_id AND effective_from<=now_at AND (effective_to IS NULL OR now_at<effective_to)) THEN
        RAISE EXCEPTION 'Tax local write is stale, revoked, at an invalid boundary or over deadline' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER verify_tax_local_write_at_commit AFTER INSERT ON accounting_schema.tax_local_write_assertions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION accounting_schema.verify_tax_local_write();

INSERT INTO authorization_schema.permissions(permission_id,code,resource,action,description,service_code,status,created_at,updated_at)
VALUES ('contract-tax_approve','TAX_APPROVE','TAX','APPROVE','Approve/reject internal Merchant profiles; not legal tax-rule approval','POSADVANCE','ACTIVE',now(),now()),
       ('contract-tax_revoke','TAX_REVOKE','TAX','REVOKE','Independent delegated Merchant profile revocation','POSADVANCE','ACTIVE',now(),now());
-- No role grants, memberships, legal rates, legacy approvals or historical snapshots are modified.

CREATE TRIGGER no_tax_timeline_truncate BEFORE TRUNCATE ON accounting_schema.tax_profile_effective_timeline
    FOR EACH STATEMENT EXECUTE FUNCTION accounting_schema.reject_tax_evidence_mutation();
CREATE TRIGGER immutable_tax_write_assertions BEFORE UPDATE OR DELETE OR TRUNCATE ON accounting_schema.tax_local_write_assertions
    FOR EACH STATEMENT EXECUTE FUNCTION accounting_schema.reject_tax_evidence_mutation();
