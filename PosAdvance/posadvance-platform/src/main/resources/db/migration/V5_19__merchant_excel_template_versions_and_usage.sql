-- AUTHORED NOT RUN. Immutable versions/bytes and use evidence; archive is append-only.
CREATE TABLE merchants_schema.excel_template_guards(merchant_id varchar(64) NOT NULL,kind varchar(32) NOT NULL,PRIMARY KEY(merchant_id,kind));
CREATE TABLE merchants_schema.excel_template_versions(
 id uuid PRIMARY KEY,family_id uuid NOT NULL,revision integer NOT NULL CHECK(revision>0),merchant_id varchar(64) NOT NULL,
 kind varchar(32) NOT NULL CHECK(kind IN ('SHIFT_OPEN','SHIFT_CLOSE','STOCK_DAILY_COUNT','STOCK_MONTHLY_COUNT')),
 store_ids jsonb NOT NULL CHECK(jsonb_typeof(store_ids)='array' AND jsonb_array_length(store_ids)>0),
 valid_from timestamptz NOT NULL,valid_to timestamptz,CHECK(valid_to IS NULL OR valid_from<valid_to),
 filename varchar(200) NOT NULL,checksum varchar(64) NOT NULL,content bytea NOT NULL CHECK(octet_length(content)<=262144),
 created_by varchar(128) NOT NULL,created_at timestamptz NOT NULL,UNIQUE(family_id,revision)
);
CREATE TABLE merchants_schema.excel_template_archives(
 id uuid PRIMARY KEY,version_id uuid NOT NULL REFERENCES merchants_schema.excel_template_versions(id),actor_id varchar(128) NOT NULL,
 effective_at timestamptz NOT NULL,recorded_at timestamptz NOT NULL,reason varchar(1000) NOT NULL
);
CREATE TABLE merchants_schema.excel_template_usage(
 id uuid PRIMARY KEY,version_id uuid NOT NULL REFERENCES merchants_schema.excel_template_versions(id),merchant_id varchar(64) NOT NULL,
 store_id varchar(64) NOT NULL,business_ref varchar(128) NOT NULL,data_hash varchar(128) NOT NULL,actor_id varchar(128) NOT NULL,
 used_at timestamptz NOT NULL,checksum varchar(64) NOT NULL,content bytea NOT NULL CHECK(octet_length(content)<=262144)
);
CREATE INDEX template_usage_scope ON merchants_schema.excel_template_usage(merchant_id,store_id,business_ref,used_at);
CREATE FUNCTION merchants_schema.reject_excel_evidence_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Excel version/use evidence is append-only' USING ERRCODE='23514'; END; $$;
CREATE TRIGGER immutable_template_versions BEFORE UPDATE OR DELETE ON merchants_schema.excel_template_versions FOR EACH ROW EXECUTE FUNCTION merchants_schema.reject_excel_evidence_mutation();
CREATE TRIGGER immutable_template_archives BEFORE UPDATE OR DELETE ON merchants_schema.excel_template_archives FOR EACH ROW EXECUTE FUNCTION merchants_schema.reject_excel_evidence_mutation();
CREATE TRIGGER immutable_template_usage BEFORE UPDATE OR DELETE ON merchants_schema.excel_template_usage FOR EACH ROW EXECUTE FUNCTION merchants_schema.reject_excel_evidence_mutation();
CREATE TRIGGER no_truncate_template_versions BEFORE TRUNCATE ON merchants_schema.excel_template_versions FOR EACH STATEMENT EXECUTE FUNCTION merchants_schema.reject_excel_evidence_mutation();
CREATE TRIGGER no_truncate_template_archives BEFORE TRUNCATE ON merchants_schema.excel_template_archives FOR EACH STATEMENT EXECUTE FUNCTION merchants_schema.reject_excel_evidence_mutation();
CREATE TRIGGER no_truncate_template_usage BEFORE TRUNCATE ON merchants_schema.excel_template_usage FOR EACH STATEMENT EXECUTE FUNCTION merchants_schema.reject_excel_evidence_mutation();
